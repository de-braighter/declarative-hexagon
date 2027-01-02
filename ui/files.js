// The files and photos of an item, as the lists below it show them: what there is, and the ways to add, look at, download
// and delete one.
import { Refused, call, complaint, contentAt, element, has, listed } from "./fields.js";
import { isPicture, keptOf } from "./pictures.js";
import { sizeOf, timeOf, wordOf } from "./words.js";

/** The types that the contract takes, as the field of the type names them. */
const typesOf = ({ fields, files }) =>
  (fields.find(({ name }) => name === files.type)?.schema.enum ?? []).filter((type) => type !== null);

/** The content of a file as a request holds it. */
const base64Of = (file) =>
  new Promise((done, failed) => {
    const reader = new FileReader();
    reader.onload = () => done(reader.result.slice(reader.result.indexOf(",") + 1));
    reader.onerror = () => failed(new Refused(wordOf("{name} cannot be read", { name: file.name })));
    reader.readAsDataURL(file);
  });

/** The browser keeps the focus inside, and gives it back afterwards. */
const open = (label, content, ...tools) => {
  const dialog = element("dialog", { "aria-label": label, onclose: () => dialog.remove() }, content);
  const close = (words) => element("button", { type: "button", onclick: () => dialog.close() }, words);
  dialog.append(element("div", { class: "tools" }, tools.length === 0 ? close(wordOf("Close")) : [...tools, close(wordOf("Cancel"))]));
  document.body.append(dialog);
  dialog.showModal();
  return dialog;
};

/** The files at one item. It draws itself anew after each change, so what somebody types into the item's form stays. */
class FilesOfItem {
  #page;
  #entry;
  #all;
  #heading;
  #types;
  #problem = element("p", { class: "problem", role: "alert" });
  #status = element("p", { role: "status" });
  #shown = element("div");

  /**
   * @param page the page of the files
   * @param entry what the item says of this list, with its own id in `where`
   * @param all the way to the whole list
   */
  constructor({ page, entry, all, label }) {
    this.#page = page;
    this.#entry = entry;
    this.#all = all;
    this.#heading = element("h2", { tabindex: -1 }, label);
    this.#types = typesOf(page);
  }

  async drawn() {
    await this.#draw();
    const canAdd = this.#page.canAdd && this.#entry.by === this.#page.files.item;
    return element("section", { class: "listed" }, this.#heading, this.#shown, canAdd && this.#adding(), this.#status, this.#problem);
  }

  async #draw() {
    const part = await listed(this.#page, this.#entry.where);
    const cards = part.items.map((file) => this.#cardOf(file));
    this.#shown.replaceChildren(
      cards.length === 0 ? element("p", {}, wordOf("Nothing here yet.")) : element("ul", { class: "files" }, cards),
      ...(part.more ? [this.#all] : []),
    );
  }

  /** Tells what was refused. Anything else is a mistake of the page. */
  async #trying(work) {
    this.#problem.textContent = "";
    try {
      await work();
    } catch (error) {
      if (!(error instanceof Refused)) throw error;
      this.#problem.replaceChildren(...complaint(error).filter(Boolean));
    }
  }

  #adding() {
    const input = element("input", {
      type: "file",
      multiple: true,
      accept: this.#types.join(),
      onchange: async () => {
        const files = [...input.files];
        input.value = "";
        input.disabled = true;
        await this.#trying(() => this.#add(files));
        input.disabled = false;
      },
    });
    return element("label", { class: "button adding" }, wordOf("Add files"), input);
  }

  /** Adds one file after the other. One that is refused does not hold up the others. */
  async #add(files) {
    const refused = [];
    for (const [at, file] of files.entries()) {
      this.#status.textContent = wordOf("Adding {number} of {total}", { number: at + 1, total: files.length });
      try {
        await this.#send(file);
      } catch (error) {
        if (!(error instanceof Refused)) throw error;
        refused.push(error);
      }
    }
    this.#status.textContent = "";
    await this.#draw();
    if (refused.length > 0) {
      throw new Refused(refused.map(({ message }) => message).join(". "), [], refused.at(-1).status);
    }
  }

  async #send(file) {
    const { path, files } = this.#page;
    const kept = await keptOf(file, this.#types);
    if (!this.#types.includes(kept.type)) {
      throw new Refused(wordOf("{name}: this type of file is not taken here", { name: file.name }));
    }
    if (kept.size > files.maxBytes) {
      throw new Refused(wordOf("{name} is larger than {size}", { name: file.name, size: sizeOf(files.maxBytes) }));
    }
    await call("POST", path, {
      [files.item]: this.#entry.where[this.#entry.by],
      [files.type]: kept.type,
      ...(files.name !== undefined && { [files.name]: kept.name }),
      [files.content]: await base64Of(kept),
    });
  }

  #pathOf(file) {
    return `${this.#page.path}/${encodeURIComponent(file.id)}`;
  }

  #cardOf(file) {
    const { files } = this.#page;
    const type = file[files.type];
    const name = file[files.name] ?? type;
    const button = (word, onclick) =>
      element("button", { type: "button", "aria-label": `${word}: ${name}`, onclick }, word);
    const canRead = has(this.#page, "read");
    const about = [
      file[files.size] !== undefined && sizeOf(file[files.size]),
      file[files.at] !== undefined && timeOf(file[files.at]),
    ].filter(Boolean);
    return element(
      "li",
      {},
      canRead && isPicture(type) && this.#previewOf(file, name),
      element("span", { class: "name" }, name),
      about.length > 0 && element("span", { class: "about" }, about.join(" · ")),
      element(
        "div",
        { class: "tools" },
        canRead && button(wordOf("Download"), () => this.#trying(() => this.#save(file, name))),
        has(this.#page, "delete") && button(wordOf("Delete"), () => this.#askToRemove(file, name)),
      ),
    );
  }

  /** The browser asks the address of the file for a picture, and gets its content. It waits until the card is in sight. */
  #previewOf(file, name) {
    const picture = (attributes) => element("img", { src: `..${this.#pathOf(file)}`, ...attributes });
    return element(
      "button",
      {
        type: "button",
        class: "picture",
        "aria-label": `${wordOf("Show")}: ${name}`,
        onclick: () => open(name, picture({ alt: name })),
      },
      picture({ alt: "", loading: "lazy" }),
    );
  }

  async #save(file, name) {
    const href = URL.createObjectURL(await contentAt(this.#pathOf(file), file[this.#page.files.type]));
    element("a", { href, download: name }).click();
    URL.revokeObjectURL(href);
  }

  #askToRemove(file, name) {
    const question = wordOf("Delete {name}?", { name });
    const remove = async () => {
      dialog.close();
      await this.#trying(async () => {
        await call("DELETE", this.#pathOf(file));
        await this.#draw();
      });
      this.#heading.focus();
    };
    const button = element("button", { type: "button", class: "main", onclick: remove }, wordOf("Delete"));
    const dialog = open(question, element("h2", {}, question), button);
  }
}

export const filesOf = (shown) => new FilesOfItem(shown).drawn();
