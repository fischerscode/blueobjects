package blueobjects.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

final class DiagramLegend extends ScrollPane {
    enum Symbol {
        FIELD, VARIABLE, BENCH, THIS, CALL, RETURN, VALUE, CONSTRUCTOR, METHOD_STATE, REWIRE, UNREACHABLE, CODE
    }

    DiagramLegend() {
        VBox content = new VBox(8,
            heading("Bindungen"),
            row(Symbol.FIELD,"Attribut zeigt auf ein Objekt"),
            row(Symbol.VARIABLE,"Parameter oder lokale Variable"),
            row(Symbol.BENCH,"Objektbank hält eine Referenz"),
            row(Symbol.THIS,"Empfänger (this)"),
            heading("Ablauf"),
            row(Symbol.CALL,"Aufruf zum Empfänger"),
            row(Symbol.RETURN,"Rückkehr zum Aufrufer"),
            row(Symbol.VALUE,"Temporärer Referenzwert","Der Ring markiert die Quelle oder das Ziel."),
            row(Symbol.CONSTRUCTOR,"Objekt wird initialisiert"),
            row(Symbol.METHOD_STATE,"Methode läuft / wartet"),
            row(Symbol.REWIRE,"Attribut erhält eine andere Referenz","Bei null verschwindet der Pfeil."),
            row(Symbol.UNREACHABLE,"Kein sichtbarer Pfad","Das Objekt kann noch im Speicher sein."),
            heading("Im Code"),
            row(Symbol.CODE,"Beobachtete Stelle im Code","F8 zeigt den nächsten Vorgang. Eine Zeile kann mehrere Schritte haben."));
        content.setPadding(new Insets(14,15,16,15));
        setContent(content);
        setFitToWidth(true);
        setHbarPolicy(ScrollBarPolicy.NEVER);
        setMinWidth(190);
        setAccessibleText("Legende des Objektdiagramms");
        getStyleClass().add("diagram-legend");
    }

    private static Label heading(String title) {
        Label label = new Label(title);
        label.getStyleClass().add("legend-heading");
        return label;
    }

    private static HBox row(Symbol symbol, String title) { return row(symbol,title,""); }

    private static HBox row(Symbol symbol, String title, String detail) {
        Canvas icon = new Canvas(44,23);
        DiagramCanvas.drawLegendGlyph(icon.getGraphicsContext2D(),symbol);
        icon.setMouseTransparent(true);
        Label label = new Label(title);
        label.setWrapText(true);
        VBox description = new VBox(2,label);
        if (!detail.isEmpty()) {
            Label hint = new Label(detail);
            hint.getStyleClass().add("legend-detail");
            hint.setWrapText(true);
            description.getChildren().add(hint);
        }
        HBox row = new HBox(9,icon,description);
        row.setAlignment(Pos.TOP_LEFT);
        HBox.setHgrow(description,Priority.ALWAYS);
        return row;
    }
}
