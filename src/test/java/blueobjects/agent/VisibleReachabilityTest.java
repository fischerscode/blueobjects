package blueobjects.agent;

import blueobjects.protocol.Wire.Field;
import blueobjects.protocol.Wire.Node;
import java.util.*;

public final class VisibleReachabilityTest {
    public static void main(String[] args) {
        // The first chain is rooted. The second has a cycle but no root and
        // points back to a live node; direction matters.
        var graph = List.of(node(1,2), node(2,3), node(3), node(4,5,2), node(5,4), node(6));
        check(marked(graph, Set.of(1L,6L)).equals(Set.of(1L,2L,3L,6L)));
        check(marked(graph, Set.of(4L)).equals(Set.of(2L,3L,4L,5L)));
        check(marked(graph, Set.of(3L)).equals(Set.of(3L)));
        check(marked(graph, Set.of()).isEmpty());
        System.out.println("PASS: transitive roots, unreachable cycles and directed reachability");
    }

    private static Node node(long id, long... targets) {
        List<Field> fields = new ArrayList<>();
        for (long target : targets) fields.add(new Field("next"+target, "next", "", target));
        return new Node(id,"node"+id,"Node",fields,List.of(),false);
    }

    private static Set<Long> marked(List<Node> graph, Set<Long> roots) {
        Set<Long> reachable = new HashSet<>();
        for (Node node : VisibleReachability.mark(graph,roots)) if (node.visiblyReachable()) reachable.add(node.id());
        return reachable;
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError("Incorrect visible reachability");
    }
}
