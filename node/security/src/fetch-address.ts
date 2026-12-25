/**
 * The address that fetch is asked at. Java's HttpURLConnection leaves the user information of an address out of
 * its request, while fetch refuses an address that holds one; so it is left out here as well.
 */
export const fetchAddressOf = (address: string): string => {
  if (!URL.canParse(address)) {
    return address;
  }
  const url = new URL(address);
  if (url.username === "" && url.password === "") {
    return address;
  }
  url.username = "";
  url.password = "";
  return url.href;
};
