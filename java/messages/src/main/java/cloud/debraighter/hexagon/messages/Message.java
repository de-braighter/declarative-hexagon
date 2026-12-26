package cloud.debraighter.hexagon.messages;

import com.fasterxml.jackson.databind.node.ObjectNode;

/** One message on its way. Its id stays the same however often it is delivered. */
public record Message(String id, String channel, ObjectNode payload) {}
