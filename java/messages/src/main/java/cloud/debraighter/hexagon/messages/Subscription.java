package cloud.debraighter.hexagon.messages;

import java.util.function.Function;

/**
 * A receiver of one channel.
 *
 * @param name its own in the whole application, and the same after every start
 * @param receive handles one message. It throws what it cannot handle where nobody keeps the message for it
 */
public record Subscription(String name, String channel, Function<Delivery, Outcome> receive) {}
