# BlueObjects 1.1.4

BlueObjects zeigt Java-Objekte und ihre Referenzen live in BlueJ. Ein wandernder Punkt zeigt, über welche Referenz ein Methodenaufruf läuft. Für Unterrichtsdemonstrationen kannst du die Ausführung verlangsamen, pausieren und mit **F8** schrittweise weitergehen.

## Installation

1. **blueobjects.jar** herunterladen und BlueJ 6.0.1 schließen.
2. Die Datei in den persönlichen Erweiterungsordner kopieren. Lege den Ordner bei Bedarf an.
   - Windows `%USERPROFILE%\bluej\extensions2`
   - Linux `~/.bluej/extensions2/`
   - macOS `~/Library/Preferences/org.bluej/extensions2/`
3. BlueJ öffnen und im Projekt **Werkzeuge → Live-Objektdiagramm** wählen.

## Ausprobieren

**BlueObjects-Beispiele-1.1.4.zip** enthält zwei eigenständige BlueJ-Projekte. ZIP entpacken und in BlueJ den Ordner **Liste** öffnen. Nach dem Übersetzen mit `new Liste()` eine Liste erzeugen und `einfuegenUndVergleichen(5)` aufrufen. Mit **Pause** und **F8** kannst du die Aufrufe über `alterKopf` und `erstes` einzeln verfolgen. Die Ausgangsliste liefert `60 → 65`.

Die Legende erklärt die Symbolik. Im Menü **Code** kannst du die aktuelle Quellzeile einmalig öffnen oder den Editor während der Vorführung automatisch nachführen lassen.
