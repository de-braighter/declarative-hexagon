/** The statuses of HTTP that a call can end with, as RFC 9110 names them. */
export const HttpStatus = {
  ok: 200,
  created: 201,
  noContent: 204,
  seeOther: 303,
  permanentRedirect: 308,
  badRequest: 400,
  unauthorized: 401,
  forbidden: 403,
  notFound: 404,
  methodNotAllowed: 405,
  conflict: 409,
  preconditionFailed: 412,
  contentTooLarge: 413,
  unsupportedMediaType: 415,
  misdirectedRequest: 421,
  unprocessableContent: 422,
  preconditionRequired: 428,
  internalServerError: 500,
  notImplemented: 501,
  badGateway: 502,
} as const;
export type HttpStatus = (typeof HttpStatus)[keyof typeof HttpStatus];
