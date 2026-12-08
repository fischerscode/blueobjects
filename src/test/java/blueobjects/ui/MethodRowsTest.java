package blueobjects.ui;

import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire.*;
import java.util.List;

public final class MethodRowsTest {
    private static final String INIT = "example.Node.<init>(int)";
    private static final String VALUE = "example.Node.getValue()";
    private static final Node NODE = new Node(1, "node1", "example.Node", List.of(), List.of(VALUE), true);

    public static void main(String[] args) {
        check(MethodNames.isConstructor(INIT) && !MethodNames.isConstructor(VALUE));
        check(MethodRows.visible(NODE, frame(Kind.CREATE,0,1,INIT,"",List.of(new Activity(1,1,INIT,true)))).equals(List.of(VALUE)));
        check(MethodRows.visible(NODE, frame(Kind.ENTER,1,2,"example.Other.run()",INIT,List.of(new Activity(1,1,INIT,false)))).equals(List.of(VALUE)));
        check(MethodRows.visible(NODE, frame(Kind.CONSTRUCTOR_EXIT,1,0,INIT,"",List.of())).equals(List.of(VALUE)));
        check(MethodRows.visible(NODE, frame(Kind.SNAPSHOT,0,0,"","",List.of())).equals(List.of(VALUE)));
        check(MethodRows.visible(NODE, frame(Kind.ENTER,0,1,"example.Parent.setValue(int)","",List.of()))
            .equals(List.of(VALUE,"example.Parent.setValue(int)")));
        System.out.println("PASS: constructor hooks never appear as transient method rows");
    }

    private static Frame frame(Kind kind, long from, long to, String method, String caller, List<Activity> activities) {
        return new Frame(1,kind,from,to,method,caller,0,"",180,List.of(NODE),activities,"",Transfer.EMPTY);
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError("Invalid method inventory during object construction");
    }
}
