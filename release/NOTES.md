BlueObjects 1.2.0 bringt ein animiertes **Sequenzdiagramm** neben das Live-Objektdiagramm. Beide Ansichten zeigen dieselbe Java-Ausführung.

## Neu in 1.2.0

- **Sequenzdiagramm.** Aufrufe und Rückgaben laufen entlang der Pfeile. Aktivierungsbalken wachsen mit der Ausführung und zeigen verschachtelte Aufrufe. Bei einer beobachteten Garbage Collection endet die Lebenslinie des freigegebenen Objekts mit einem Kreuz.
- **Navigation.** Der Sequenzverlauf bleibt beim Ansichtswechsel erhalten. **Folgen** hält die aktuelle Nachricht und die Empfängerkarte im Bild. Mit dem Zoom kannst du Details lesen oder mehr Lebenslinien gleichzeitig betrachten.
- **Werkzeuge.** Tempo, **Pause**, **F8**, **Werte** und die Legende funktionieren in beiden Ansichten. Im Objektdiagramm schaltet **Methoden** die Methodenzeilen direkt ein oder aus. Im Sequenzverlauf kannst du eine Nachricht auswählen und ihre Codezeile in BlueJ öffnen.

## Installieren und ausprobieren

1. **blueobjects.jar** aus diesem Release herunterladen und BlueJ 6.0.1 vollständig schließen.
2. Die bisherige JAR im persönlichen Erweiterungsordner ersetzen.
   - Windows `%USERPROFILE%\bluej\extensions2`
   - Linux `~/.bluej/extensions2/`
   - macOS `~/Library/Preferences/org.bluej/extensions2/`
3. Ein Projekt öffnen und **Werkzeuge → Live-Diagramme** wählen. Im Listenbeispiel lässt sich mit `summe()` der Wechsel zwischen **Objekte** und **Sequenz** ausprobieren.

[Vorführung mit GIFs und Beispielen](https://github.com/fischerscode/blueobjects/blob/v1.2.0/README.md)
