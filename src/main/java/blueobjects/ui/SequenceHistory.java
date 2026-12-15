package blueobjects.ui;

import blueobjects.protocol.MethodNames;
import blueobjects.protocol.Wire;
import blueobjects.protocol.Wire.Frame;
import blueobjects.protocol.Wire.SourcePosition;
import blueobjects.protocol.Wire.Transfer;
import blueobjects.protocol.Wire.TransferValue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Bounded, frame-independent history shared by both diagram views. */
final class SequenceHistory {
    static final int CAPACITY = Wire.MAX_SEQUENCE_MESSAGES;

    enum Type { CALL, CREATE, RETURN, RESULT, THROW, GAP, COLLECTED }

    record Lane(long object, String owner) {
        static final Lane OUTSIDE = new Lane(0, "");
    }

    record Participant(Lane lane, String name, String detail) {}

    record Message(long sequence, Type type, Lane from, Lane to, long thread, String method,
                   Transfer transfer, SourcePosition source, String exception, List<Lane> reclaimed) {
        boolean isNotice() { return type == Type.GAP || type == Type.COLLECTED; }

        String label(boolean values) {
            return switch (type) {
                case CALL -> invocation(MethodNames.display(method), values, false);
                case CREATE -> "«erzeugen»";
                case RETURN -> values && !transfer.isEmpty() ? transfer.values().getFirst().text() : "";
                case RESULT -> "Objektreferenz";
                case THROW -> exception.replace('$', '.');
                case GAP -> "Aufzeichnung unterbrochen";
                case COLLECTED -> "Freigegeben";
            };
        }

        String callDetails(boolean values) {
            return invocation(MethodNames.display(method), values, true);
        }

        String creationDetails(Participant instance, boolean values) {
            String type = instance.detail();
            String description = type.isEmpty() ? "Objekterzeugung" : "Neues Objekt vom Typ " + type;
            String role = !type.isEmpty() && !type.equals(simple(owner(method)))
                ? "Konstruktor der Oberklasse" : "Beobachteter Konstruktor";
            return description + "\n" + role + " " + constructor(values);
        }

        private String constructor(boolean values) {
            return invocation(simple(owner(method))
                + MethodNames.display(method).substring("<init>".length()), values, true);
        }

        private String invocation(String signature, boolean values, boolean parameterNames) {
            if (!values || transfer.isEmpty()) return signature;
            String arguments = transfer.values().stream().map(v -> parameterNames ? v.parameter() + " = " + v.text() : v.text())
                .collect(Collectors.joining(", "));
            if (transfer.omitted() > 0) arguments += ", …";
            return signature.substring(0, signature.indexOf('(') + 1) + arguments + ")";
        }
    }

    record Activation(Lane lane, int row, int endRow, int slot) {}
    record Placement(int fromSlot, int toSlot) {}
    record Layout(List<Placement> placements, List<Activation> activations) {}
    private record OpenCall(Lane lane, long thread, String method, int row, int slot) {}

    private final Map<Lane, Participant> participants = new LinkedHashMap<>();
    private final ArrayDeque<Message> messages = new ArrayDeque<>();
    private final Set<Lane> reclaimed = new HashSet<>();
    private long generation = -1;
    private long nextNotice = -1;
    private boolean interrupted;
    private boolean trimmed;

    List<Participant> participants() { return List.copyOf(participants.values()); }
    List<Message> messages() { return List.copyOf(messages); }
    boolean isTrimmed() { return trimmed; }
    boolean isEmpty() { return messages.isEmpty(); }

    void clear() {
        participants.clear();
        messages.clear();
        reclaimed.clear();
        nextNotice = -1;
        interrupted = false;
        trimmed = false;
    }

    void interrupt() {
        if (!messages.isEmpty()) interrupted = true;
    }

    boolean accept(Frame frame) {
        boolean changed = false;
        if (generation != frame.generation()) {
            clear();
            generation = frame.generation();
            changed = true;
        }

        Map<Long, Participant> names = new HashMap<>();
        for (var node : frame.nodes()) {
            Lane lane = new Lane(node.id(), "");
            Participant participant = new Participant(lane, node.name(), simple(node.type()));
            names.put(node.id(), participant);
            Participant existing = participants.get(lane);
            if (existing != null && !existing.equals(participant)) {
                participants.put(lane, participant);
                changed = true;
            }
        }

        Type type = switch (frame.kind()) {
            case ENTER -> Type.CALL;
            case CREATE -> Type.CREATE;
            case EXIT -> frame.exception().isEmpty() ? Type.RETURN : Type.THROW;
            case CONSTRUCTOR_EXIT -> frame.exception().isEmpty() ? null : Type.THROW;
            case NEW_RESULT -> Type.RESULT;
            default -> null;
        };
        if (type != null) appendMessage(frame, type, names);
        List<Lane> newlyReclaimed = frame.reclaimed().stream().map(id -> lane(id, ""))
            .filter(participants::containsKey).filter(reclaimed::add).toList();
        if (!newlyReclaimed.isEmpty()) addNotice(Type.COLLECTED, newlyReclaimed);
        trim();
        return changed || type != null || !newlyReclaimed.isEmpty();
    }

    private void addNotice(Type type, List<Lane> lanes) {
        messages.addLast(new Message(nextNotice--, type, null, null, 0, "", Transfer.EMPTY, null, "", lanes));
    }

    private void appendMessage(Frame frame, Type type, Map<Long, Participant> names) {
        if (interrupted) {
            addNotice(Type.GAP, List.of());
            interrupted = false;
        }

        // NEW_RESULT is sent from the creator to the object in the object view.
        // In the sequence view its dashed reply goes back to the creator.
        boolean result = type == Type.RESULT;
        boolean reply = type == Type.RETURN || type == Type.THROW;
        Lane from = result ? lane(frame.to(), "") : lane(frame.from(), reply ? frame.method() : frame.caller());
        Lane to = result ? lane(frame.from(), frame.method()) : lane(frame.to(), reply ? frame.caller() : frame.method());
        addParticipant(from, names);
        addParticipant(to, names);
        List<TransferValue> values = frame.transfer().values().stream().map(value -> {
            Participant reference = names.get(value.reference());
            return reference == null ? value : new TransferValue(value.parameter(), reference.name(), value.reference());
        }).toList();
        messages.addLast(new Message(frame.sequence(), type, from, to, frame.thread(), frame.method(),
            new Transfer(values, frame.transfer().omitted()), frame.source(), frame.exception(), List.of()));
    }

    private void trim() {
        if (messages.size() > CAPACITY) {
            trimmed = true;
            while (messages.size() > CAPACITY) messages.removeFirst();
            if (messages.getFirst().type() == Type.GAP) messages.removeFirst();
            Set<Lane> inUse = new HashSet<>();
            for (Message message : messages) {
                inUse.add(message.from());
                inUse.add(message.to());
                inUse.addAll(message.reclaimed());
            }
            participants.keySet().retainAll(inUse);
            reclaimed.retainAll(inUse);
        }
    }

    private void addParticipant(Lane lane, Map<Long, Participant> names) {
        participants.computeIfAbsent(lane, key -> {
            if (key.equals(Lane.OUTSIDE)) return new Participant(key, "Extern", "");
            if (key.object() == 0) return new Participant(key, simple(key.owner()), "Klasse");
            return names.getOrDefault(key.object(), new Participant(key, "Objekt #" + key.object(), ""));
        });
    }

    private static Lane lane(long object, String signature) {
        return new Lane(object, object == 0 ? owner(signature) : "");
    }

    private static String owner(String signature) {
        int end = signature.lastIndexOf('.', signature.indexOf('('));
        return end < 0 ? "" : signature.substring(0, end);
    }

    private static String simple(String type) {
        return type.substring(type.lastIndexOf('.') + 1).replace('$', '.');
    }

    static Layout layout(List<Message> messages) {
        List<Placement> placements = new ArrayList<>();
        List<Activation> activations = new ArrayList<>();
        List<OpenCall> open = new ArrayList<>();
        for (int row = 0; row < messages.size(); row++) {
            Message message = messages.get(row);
            if (message.type() == Type.GAP) {
                for (OpenCall call : open)
                    activations.add(new Activation(call.lane(), call.row(), row - 1, call.slot()));
                open.clear();
                placements.add(new Placement(-1, -1));
                continue;
            }
            if (message.type() == Type.COLLECTED) {
                for (var calls = open.iterator(); calls.hasNext();) {
                    OpenCall call = calls.next();
                    if (message.reclaimed().contains(call.lane())) {
                        activations.add(new Activation(call.lane(), call.row(), row, call.slot()));
                        calls.remove();
                    }
                }
                placements.add(new Placement(-1, -1));
                continue;
            }

            boolean returns = message.type() == Type.RETURN || message.type() == Type.THROW;
            int index = returns ? find(open, message.from(), message.thread(), message.method()) : -1;
            int fromSlot = -1;
            if (index >= 0) {
                OpenCall call = open.remove(index);
                activations.add(new Activation(call.lane(), call.row(), row, call.slot()));
                fromSlot = call.slot();
            } else if (!returns && message.type() != Type.RESULT) {
                fromSlot = slotOf(open, message.from(), message.thread());
            }
            int toSlot = -1;
            if (message.type() == Type.CALL) {
                Set<Integer> occupied = new HashSet<>();
                for (OpenCall call : open) {
                    if (call.lane().equals(message.to())) occupied.add(call.slot());
                }
                toSlot = 0;
                while (occupied.contains(toSlot)) toSlot++;
                open.add(new OpenCall(message.to(), message.thread(), message.method(), row, toSlot));
            } else if (message.type() != Type.CREATE) {
                toSlot = slotOf(open, message.to(), message.thread());
            }
            placements.add(new Placement(fromSlot, toSlot));
        }
        for (OpenCall call : open) activations.add(new Activation(call.lane(), call.row(), -1, call.slot()));
        return new Layout(List.copyOf(placements), List.copyOf(activations));
    }

    private static int find(List<OpenCall> open, Lane lane, long thread, String method) {
        for (int i = open.size() - 1; i >= 0; i--) {
            OpenCall call = open.get(i);
            if (call.thread() == thread && call.lane().equals(lane)
                    && (method == null || call.method().equals(method))) return i;
        }
        return -1;
    }

    private static int slotOf(List<OpenCall> open, Lane lane, long thread) {
        int index = find(open, lane, thread, null);
        return index < 0 ? -1 : open.get(index).slot();
    }
}
