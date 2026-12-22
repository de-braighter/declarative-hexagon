package cloud.debraighter.hexagon;

/**
 * One call of one operation on its way through the hexagon and back. Every part and every hook
 * works on this same structure: the input is read from it, the output is written to it.
 *
 * @param <I> the input, as the operation declares it
 * @param <O> the output, as the operation declares it
 */
public final class Call<I, O> {
  private final Operation<I, O> operation;
  private I input;
  private O output;

  private Call(Operation<I, O> operation, I input) {
    this.operation = operation;
    this.input = input;
  }

  public static <I, O> Call<I, O> of(Operation<I, O> operation, I input) {
    return new Call<>(operation, input);
  }

  public Operation<I, O> operation() {
    return operation;
  }

  public I input() {
    return input;
  }

  public Call<I, O> input(I input) {
    this.input = input;
    return this;
  }

  /** Null on the way in, and on the way back if there is nothing to return. */
  public O output() {
    return output;
  }

  public Call<I, O> output(O output) {
    this.output = output;
    return this;
  }
}
