import type { ApplicationFile } from "@de-braighter/hexagon-core";
import { type Drawn, ownPage, pageOfFolder } from "@de-braighter/hexagon-ui";

/** The page that draws the application: the own one, or the folder of another page, which raises if it is none. */
export const drawnOf = (folder: ApplicationFile | undefined): Drawn => {
  if (folder === undefined) {
    return ownPage();
  }
  const page = pageOfFolder(folder);
  if ("problem" in page) {
    throw new Error(page.problem);
  }
  return page.drawn;
};
