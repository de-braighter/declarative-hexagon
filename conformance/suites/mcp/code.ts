/**
 * The handwritten code that McpNodeTest gives the Node.js build, as McpTest registers it in Java: the hook broken
 * fails with a secret, which an agent must never hear.
 */
export const hooks = {
  broken: (): void => {
    throw new Error("the secret");
  },
};
