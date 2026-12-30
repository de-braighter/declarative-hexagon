import { callUnderWay } from "../calls-under-way.ts";
import { type ApplicationEvent, EventKind } from "../events.ts";
import { LogFormat } from "./settings.ts";

/** How much an event matters to whoever runs the application. */
const Level = { info: "info", error: "error" } as const;
type Level = (typeof Level)[keyof typeof Level];

/** Where the events of an application are written, each as one entry. */
export interface Log {
  info(message: string): void;
  error(message: string, error?: unknown): void;
  /** Something that has happened in the application, with its members beside the words where the log is JSON. */
  event(event: ApplicationEvent): void;
}

/** The log in the format. In JSON every event is one line, also where its message or its error has several. */
export const logOf = (format: LogFormat, writeLine: (line: string) => void): Log => {
  const isJson = format === LogFormat.json;
  const write = (level: Level, message: string, error?: unknown): void =>
    writeLine(
      isJson
        ? jsonLineOf(level, message, { ...callOfLine(), ...errorOfLine(error) })
        : [message, ...(error === undefined ? [] : [detailsOf(error)])].join("\n"),
    );
  return {
    info: (message) => write(Level.info, message),
    error: (message, error) => write(Level.error, message, error),
    event: (event) => {
      const message = wordsOf(event);
      writeLine(isJson ? jsonLineOf(levelOf(event), message, event) : message);
    },
  };
};

const jsonLineOf = (level: Level, message: string, members: object): string =>
  JSON.stringify({ time: new Date().toISOString(), level, message, ...members });

/** The id of the call that went wrong, so that its other events can be found. */
const callOfLine = (): object => {
  const call = callUnderWay();
  return call === undefined ? {} : { callId: call.id };
};

const errorOfLine = (error: unknown): object => (error === undefined ? {} : { error: detailsOf(error) });

const FIRST_FAILURE = 500;
const levelOf = (event: ApplicationEvent): Level =>
  event.event === EventKind.call && event.status >= FIRST_FAILURE ? Level.error : Level.info;

const wordsOf = (event: ApplicationEvent): string => {
  switch (event.event) {
    case EventKind.call:
      return `${event.method} ${event.path}${event.operation === undefined ? "" : ` for ${event.operation}`}: ${event.status} in ${event.milliseconds} ms`;
    case EventKind.sent:
      return `Message ${event.messageId} on ${event.channel} is sent`;
    case EventKind.received:
      return `${event.receiver}: message ${event.messageId} on ${event.channel} is received: ${event.reception}`;
  }
};

const detailsOf = (error: unknown): string =>
  error instanceof Error ? (error.stack ?? error.message) : String(error);
