import { LogFormat } from "./settings.ts";

/** How much an event matters to whoever runs the application. */
const Level = { info: "info", error: "error" } as const;
type Level = (typeof Level)[keyof typeof Level];

/** Where the events of an application are written, each as one entry. */
export interface Log {
  info(message: string): void;
  error(message: string, error?: unknown): void;
}

/** The log in the format. In JSON every event is one line, also where its message or its error has several. */
export const logOf = (format: LogFormat, writeLine: (line: string) => void): Log => {
  const write = (level: Level, message: string, error?: unknown): void =>
    writeLine(
      format === LogFormat.json
        ? jsonLineOf(level, message, error)
        : [message, ...(error === undefined ? [] : [detailsOf(error)])].join("\n"),
    );
  return {
    info: (message) => write(Level.info, message),
    error: (message, error) => write(Level.error, message, error),
  };
};

const jsonLineOf = (level: Level, message: string, error: unknown): string =>
  JSON.stringify({
    time: new Date().toISOString(),
    level,
    message,
    ...(error === undefined ? {} : { error: detailsOf(error) }),
  });

const detailsOf = (error: unknown): string =>
  error instanceof Error ? (error.stack ?? error.message) : String(error);
