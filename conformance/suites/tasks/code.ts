/**
 * The handwritten code that TasksNodeTest gives the Node.js build, as TasksSuite registers it in Java: the hook
 * meet lets two callers meet right before the store writes. The test holds the meeting, so the hook asks it.
 */
const meeting = process.env.HEXAGON_MEETING;

export const hooks = {
  meet: async (): Promise<void> => {
    if (meeting === undefined) {
      throw new Error("HEXAGON_MEETING names no address of the test's meeting");
    }
    const answer = await fetch(meeting);
    if (!answer.ok) {
      throw new Error(`The meeting of the test answered ${answer.status}`);
    }
  },
};
