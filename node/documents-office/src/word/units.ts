// The units of a file of Word.
import { MILLIMETRES_PER_INCH } from "../measures.ts";

/** Word measures a page in twips, the twentieth of a point. */
export const TWIPS_PER_INCH = 1440;
const TWIPS_PER_MILLIMETRE = TWIPS_PER_INCH / MILLIMETRES_PER_INCH;

export const twipsOf = (millimetres: number): number => Math.round(millimetres * TWIPS_PER_MILLIMETRE);
