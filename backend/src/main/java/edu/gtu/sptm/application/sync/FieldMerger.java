package edu.gtu.sptm.application.sync;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Three-way merge of the fields that a device changed with the server's current state (SDD 3.6.3). */
final class FieldMerger {

    /**
     * @param merged    the server's state with the device's changes
     * @param conflicts fields that were changed on both sides to different values
     */
    record Result(ObjectNode merged, Set<String> conflicts) {
    }

    private FieldMerger() {
    }

    /**
     * @param base   the device's values before its change; null: unknown
     * @param local  the fields that the device changed
     * @param remote the server's current state
     */
    static Result merge(ObjectNode base, ObjectNode local, ObjectNode remote) {
        ObjectNode merged = remote.deepCopy();
        Set<String> conflicts = new TreeSet<>();
        for (Map.Entry<String, JsonNode> change : local.properties()) {
            String field = change.getKey();
            JsonNode mine = change.getValue();
            JsonNode theirs = valueOf(remote, field);
            if (!same(mine, theirs)) {
                boolean unchangedOnServer = base != null && base.has(field) && same(valueOf(base, field), theirs);
                if (!unchangedOnServer) {
                    conflicts.add(field);
                }
                merged.set(field, mine);
            }
        }
        return new Result(merged, conflicts);
    }

    private static List<JsonNode> normalized(JsonNode array) {
        List<JsonNode> elements = new ArrayList<>();
        for (JsonNode element : array) {
            elements.add(element instanceof ObjectNode o ? o.deepCopy().without("position") : element);
        }
        if (elements.stream().allMatch(JsonNode::isTextual)) {
            elements.sort(Comparator.comparing(JsonNode::asText));
        }
        return elements;
    }

    /** A missing field equals null. */
    private static JsonNode valueOf(ObjectNode node, String field) {
        JsonNode value = node.get(field);
        return value == null ? NullNode.instance : value;
    }

    /**
     * Compares meaning, not spelling: 10:00Z is 10:00:00.000Z, a list of ids has no order, and checklist items
     * may carry the {@code position} that a device received although their order already says it.
     */
    static boolean same(JsonNode a, JsonNode b) {
        if (a.isArray() && b.isArray()) {
            return normalized(a).equals(normalized(b));
        }
        if (a.equals(b)) {
            return true;
        }
        if (a.isNumber() && b.isNumber()) {
            return a.decimalValue().compareTo(b.decimalValue()) == 0;
        }
        if (a.isTextual() && b.isTextual()) {
            try {
                return Instant.parse(a.asText()).equals(Instant.parse(b.asText()));
            } catch (DateTimeException e) {
                return false;
            }
        }
        return false;
    }
}
