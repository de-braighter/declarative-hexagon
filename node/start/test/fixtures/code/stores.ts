/** A note that no start keeps, whatever a caller asks for. */
const items = [{ id: "1", text: "kept elsewhere" }];

export const stores = {
  "/notes": {
    list: async () => ({ items, total: items.length }),
    create: async (item: unknown) => item,
    read: async () => undefined,
    update: async () => undefined,
    delete: async () => undefined,
    snapshotOf: async () => undefined,
  },
};
