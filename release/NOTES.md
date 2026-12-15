BlueObjects 1.2.1 korrigiert die Anzeige lokaler Referenzen, die Quellzeilen bei Ausnahmen und die automatische Vergabe von Objektnamen.

## Änderungen in 1.2.1

- **Lokale Variablen.** Bei der nächsten Referenzzuweisung nach einem Block verschwinden abgelaufene Variablen aus dem Diagramm. Wenn damit der letzte sichtbare Pfad zu einem Objekt entfällt, wird seine Karte grau.
- **Ausnahmen.** Wenn eine Ausnahme eine Methode verlässt, kannst du bei vorhandenen Zeileninformationen zur betreffenden Codezeile springen. Das funktioniert auch bei einer Division durch null.
- **Objektnamen.** Automatisch vergebene Namen bleiben auch dann eindeutig, wenn Klassennamen wie `A` und `A1` sonst beide den Namen `a11` ergeben würden.
- **Vererbung.** Im Sequenzdiagramm nennt der Tooltip zur Objekterzeugung den tatsächlichen Objekttyp und kennzeichnet den Konstruktor der Oberklasse.

## Installieren und ausprobieren

1. **blueobjects.jar** aus diesem Release herunterladen und BlueJ 6.0.1 vollständig schließen.
2. Die bisherige JAR im persönlichen Erweiterungsordner ersetzen.
   - Windows `%USERPROFILE%\bluej\extensions2`
   - Linux `~/.bluej/extensions2/`
   - macOS `~/Library/Preferences/org.bluej/extensions2/`
3. Ein Projekt öffnen und **Werkzeuge → Live-Diagramme** wählen. Im Listenbeispiel lässt sich mit `summe()` der Wechsel zwischen **Objekte** und **Sequenz** ausprobieren.

[Vorführung mit GIFs und Beispielen](https://github.com/fischerscode/blueobjects/blob/v1.2.1/README.md)
