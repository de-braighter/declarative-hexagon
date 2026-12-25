// The look and the parts of the application's own, which ui.yaml names. The page serves their files below own/.

/** Reads the style and shows the logo, and defines the parts' elements. A part that fails leaves the page whole. */
export const takeOwn = async (app, title) => {
  if (app.look?.style) {
    document.head.append(Object.assign(document.createElement("link"), { rel: "stylesheet", href: app.look.style }));
  }
  if (app.look?.logo) {
    // The name of the application stands beside it, so the picture tells nothing more.
    title.before(Object.assign(document.createElement("img"), { src: app.look.logo, alt: "", className: "logo" }));
  }
  await Promise.all((app.parts ?? []).map((part) => definedOf(part)));
};

const definedOf = async (part) => {
  try {
    await import(`./${part.script}`);
  } catch (error) {
    console.error(`The part ${part.name} cannot be read`, error);
  }
};

/**
 * The parts that the page shows on an item, each the element of its name, which knows the item, the page and the view.
 * The application decides what is true; a part only shows it.
 */
export const partsOf = (app, page, item) =>
  (page.parts ?? []).map((name) => Object.assign(document.createElement(name), { item, page, app }));
