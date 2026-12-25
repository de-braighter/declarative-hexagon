const JSON_TYPE = "application/json";
const JSON_SUFFIX = "+json";

/** Whether a Content-Type names JSON, as Nimbus's ContentTypeUtils accepts it: application/json, or a type of +json. */
export const isJsonType = (contentType: string | null): boolean => {
  const type = (contentType ?? "").split(";")[0]?.trim().toLowerCase() ?? "";
  return type === JSON_TYPE || (type.startsWith("application/") && type.endsWith(JSON_SUFFIX));
};
