package cloud.debraighter.hexagon.messages;

/**
 * A message that is handed over.
 *
 * @param attempt how many times that has been tried by now, this time included
 */
public record Delivery(Message message, int attempt) {}
