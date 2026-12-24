import { javaIntegerOf } from "./java-digit.ts";
import { JavaClass, javaSplit } from "./java-text.ts";

const IPV4 = /^([0-9]{1,3})\.([0-9]{1,3})\.([0-9]{1,3})\.([0-9]{1,3})$/;
const PREFIX_DIGITS = /^[0-9]{1,3}$/;
const ZONE_ID = new RegExp(`^[^${JavaClass.space.slice(1, -1)}/%]+$`, "u");
const MOST_OCTET = 255;
const MOST_PREFIX_BITS = 128;
const MOST_GROUPS = 8;
const MOST_GROUP_DIGITS = 4;
const MOST_GROUP = 0xffff;
const HEXADECIMAL = 16;
const DECIMAL = 10;
const GROUPS_OF_IPV4 = 2;

/** Whether a text is an IPv4 address, as Apache's `InetAddressValidator` judges it: no leading zero, no part past 255. */
export const isInet4Address = (text: string): boolean => {
  const parts = IPV4.exec(text)?.slice(1) ?? [];
  const isPart = (part: string): boolean =>
    (javaIntegerOf(part, DECIMAL) ?? MOST_OCTET + 1) <= MOST_OCTET &&
    !(part.length > 1 && part.startsWith("0"));
  return parts.length > 0 && parts.every(isPart);
};

/** The address before a prefix and a zone, or none when either is malformed, as the validator reads them. */
const addressOf = (text: string): string | undefined => {
  const [address = "", prefix, ...morePrefixes] = text.split("/");
  if (morePrefixes.length > 0) {
    return undefined;
  }
  if (prefix !== undefined && !(PREFIX_DIGITS.test(prefix) && Number(prefix) <= MOST_PREFIX_BITS)) {
    return undefined;
  }
  const [bare = "", zone, ...moreZones] = address.split("%");
  const isZone = zone === undefined || ZONE_ID.test(zone);
  return moreZones.length === 0 && isZone ? bare : undefined;
};

/** The groups of an address split at its colons, with `::` at its ends counted as the validator counts it. */
const groupsOf = (address: string): string[] => {
  const groups = javaSplit(address, ":");
  if (!address.includes("::")) {
    return groups;
  }
  if (address.endsWith("::")) {
    return [...groups, ""];
  }
  return address.startsWith("::") && groups.length > 0 ? groups.slice(1) : groups;
};

/** How many groups a part of an address stands for: two for an IPv4 address at its end, else one; none if wrong. */
const countOfGroup = (group: string, isLast: boolean): number | undefined => {
  if (isLast && group.includes(".")) {
    return isInet4Address(group) ? GROUPS_OF_IPV4 : undefined;
  }
  const value = group.length > MOST_GROUP_DIGITS ? undefined : javaIntegerOf(group, HEXADECIMAL);
  return value === undefined || value < 0 || value > MOST_GROUP ? undefined : 1;
};

/** A step that adds the groups of one part to the count, or ends it where the part is wrong. */
const countStepOf =
  (groups: readonly string[]) =>
  (count: number | undefined, group: string, place: number): number | undefined => {
    if (count === undefined) {
      return undefined;
    }
    if (group === "") {
      return groups[place - 1] === "" ? undefined : count + 1;
    }
    const counted = countOfGroup(group, place === groups.length - 1);
    return counted === undefined ? undefined : count + counted;
  };

/** The count of groups that the parts stand for, or none when a part is wrong or two empty parts follow each other. */
const countOfGroups = (groups: readonly string[]): number | undefined =>
  groups.reduce<number | undefined>(countStepOf(groups), 0);

/** Whether a text is an IPv6 address, as Apache's `InetAddressValidator.isValidInet6Address` judges it. */
export const isInet6Address = (text: string): boolean => {
  const address = addressOf(text);
  if (address === undefined) {
    return false;
  }
  const isCompressed = address.includes("::");
  if (isCompressed && address.indexOf("::") !== address.lastIndexOf("::")) {
    return false;
  }
  const isOpenStart = address.startsWith(":") && !address.startsWith("::");
  const isOpenEnd = address.endsWith(":") && !address.endsWith("::");
  const groups = groupsOf(address);
  const count = isOpenStart || isOpenEnd || groups.length > MOST_GROUPS ? undefined : countOfGroups(groups);
  return count !== undefined && count <= MOST_GROUPS && (count >= MOST_GROUPS || isCompressed);
};

/** Whether a text is an IPv4 or an IPv6 address, as the validator of an email's domain in brackets asks. */
export const isInetAddress = (text: string): boolean => isInet4Address(text) || isInet6Address(text);
