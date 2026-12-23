// A text of a definition, read as a small subset of Markdown.
import { fill } from "./cells.ts";
import type { Ctx } from "./context.ts";
import type { Scope } from "./expr.ts";
import type { Block, Run } from "./model.ts";

/** Markdown subset. Structure is read before the data is filled in, so data never becomes markup. */
export function text(source: string, scope: Scope, ctx: Ctx): Block[] {
  const inline = (s: string): Run[] => {
    const runs: Run[] = [];
    // Neighbours of one look are one run, so the model does not show where a value was filled in.
    const push = (run: Run) => {
      const last = runs.at(-1);
      if (last && !last.page && !run.page && last.bold === run.bold && last.italic === run.italic) last.text += run.text;
      else runs.push(run);
    };
    let bold = false, italic = false;
    for (const part of s.split(/(\{[^}]*\}|\*\*|\*)/)) {
      if (part === "**") bold = !bold;
      else if (part === "*") italic = !italic;
      else if (ctx.band && (part === "{page}" || part === "{pages}")) push({ text: "", page: part === "{page}" ? "current" : "total", ...(bold && { bold }), ...(italic && { italic }) });
      else if (part) push({ text: part.startsWith("{") && part.endsWith("}") ? fill(part.slice(1, -1), scope, ctx) : part, ...(bold && { bold }), ...(italic && { italic }) });
    }
    return runs;
  };
  const out: Block[] = [];
  let para: string[] = [];
  const flush = () => { if (para.length) out.push({ kind: "paragraph", runs: inline(para.join("\n")) }); para = []; };
  for (const line of source.split("\n").map((l) => l.trimEnd())) {
    const heading = /^(#{1,3}) (.+)$/.exec(line), image = /^!\[([\d.]*)\]\(([^)]+)\)$/.exec(line), item = /^(-|\d+\.) (.+)$/.exec(line);
    if (heading) { flush(); out.push({ kind: "heading", level: heading[1]!.length, runs: inline(heading[2]!) }); }
    else if (image) {
      flush();
      const loaded = ctx.image(image[2]!);
      const mm = image[1] ? Number(image[1]) : (loaded.width * 25.4) / 96;
      if (!(mm > 0)) throw new Error(`the width of the image ${image[2]!} must be a number of mm above 0`);
      out.push({ kind: "image", image: loaded, mm });
    }
    else if (line === "---") { flush(); out.push({ kind: "pagebreak" }); }
    else if (item) {
      flush();
      const ordered = item[1] !== "-", last = out.at(-1);
      if (last?.kind === "list" && last.ordered === ordered) last.items.push(inline(item[2]!));
      else out.push({ kind: "list", ordered, items: [inline(item[2]!)] });
    } else if (line === "") flush();
    else para.push(line);
  }
  flush();
  return out;
}
