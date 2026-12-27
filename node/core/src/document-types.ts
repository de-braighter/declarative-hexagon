import { type ContractReading, targetOf } from "./contract-document.ts";
import { JSON_TYPE } from "./contract-operation.ts";
import { type Json, memberOf, membersOf } from "./json.ts";
import { Operations } from "./operation.ts";

/**
 * What reading one item answers beside JSON. A media type is named without its parameters, which say nothing of the
 * form.
 */
export const documentTypesOf = (reading: ContractReading, read: Json | undefined): readonly string[] => {
  const response = targetOf(reading, memberOf(memberOf(read, "responses"), String(Operations.read.status)));
  const types = membersOf(memberOf(response, "content")).map(([type]) => mediaTypeOf(type));
  return [...new Set(types)].filter((type) => type !== JSON_TYPE);
};

const mediaTypeOf = (written: string): string => (written.split(";")[0] ?? "").trim().toLowerCase();
