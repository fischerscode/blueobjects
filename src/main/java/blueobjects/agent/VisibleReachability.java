package blueobjects.agent;

import blueobjects.protocol.Wire.Node;
import java.util.*;

/**
 * Reachability in the displayed graph, not a JVM heap-root or liveness analysis.
 * In particular, unobserved local/static/library references may retain a node.
 */
final class VisibleReachability {
    private VisibleReachability() {}

    static List<Node> mark(List<Node> nodes, Set<Long> roots) {
        Map<Long, Node> byId = new HashMap<>();
        for (Node node : nodes) byId.put(node.id(), node);
        Set<Long> reached = new HashSet<>();
        Deque<Long> pending = new ArrayDeque<>(roots);
        while (!pending.isEmpty()) {
            long id = pending.removeFirst();
            Node node = byId.get(id);
            if (node == null || !reached.add(id)) continue;
            for (var field : node.fields()) {
                if (field.target() != 0) pending.addLast(field.target());
            }
        }
        return nodes.stream().map(n -> new Node(n.id(), n.name(), n.type(), n.fields(),
            n.methods(), reached.contains(n.id()), n.onBench())).toList();
    }
}
