# BlueObjects 0.5.0 – BlueJ 6.0.1 (Windows, x64)

1. ZIP vollständig in einen beschreibbaren Ordner entpacken.
2. **BlueObjects.cmd** starten. Java-Installation und Administratorrechte sind nicht nötig.
3. BlueJ öffnet **Liste**. Auf **Übersetzen** klicken.
4. Rechtsklick auf `Liste` → `new Liste()`. Das Objekt enthält bereits drei Knoten und einen Abschluss.
5. **Werkzeuge → Live-Objektdiagramm** öffnen (eigenständiges Fenster).

Neue Objekte erscheinen als wachsende Karten mit einem Plus im Kopf. Konstruktoren sind keine Methoden-Zeilen.

Aktiviere **Werte** und wähle für eine Vorführung ein langsames Tempo. Bei `vorneEinfuegen(5)` fliegen die Zahl und eine Referenz auf den bisherigen ersten Knoten zum neuen Knoten. Die beiden lilafarbenen Referenzmarken zeigen **dasselbe Objekt**: Die Referenz wird kopiert, der Knoten nicht. Bei `laenge()` fließen die Zahlen als Rückgabewerte zurück.

Auf der Objektbank am Listenobjekt ausprobieren:

| Methode | Beobachtung |
| --- | --- |
| `laenge()` | Rekursion bis zum Abschluss |
| `summe()` | Methodenaufrufe und Rückgaben |
| `anhaengen(40)` | Neue Verbindung in der Kette |
| `vorneEinfuegen(5)` | Die erste Referenz wechselt |
| `vorneEntfernen()` | Die erste Verbindung löst sich und verbindet sich mit dem nächsten Element; der alte Knoten wird grau |

Nach `vorneEntfernen()`: Auf **GC** mit dem Papierkorb-Symbol klicken. Java bekommt eine Anfrage zur Garbage Collection. Grau bedeutet „ohne sichtbare Wurzel“; andere Referenzen, etwa in lokalen Variablen, können ein Objekt weiterhin am Leben halten. Es verschwindet erst, wenn es tatsächlich eingesammelt wurde.

Das Symbol mit dem Auge blendet Methoden ein/aus, das Raster-Symbol ordnet die Objekte neu an. Der Regler verändert das Tempo. Die letzte Stufe führt ohne künstliche Verzögerung aus.

Das frühere Beispiel **Verleih** ist ebenfalls enthalten. In **Projekt.txt** kann ein anderer Projektordner eingetragen werden (absolut oder relativ zum Portable-Ordner). BlueJ lässt auch das normale Öffnen weiterer Projekte zu.

Die Einstellungen und der Laufzeit-Datenaustausch bleiben im Ordner **Einstellungen**. Es findet keine Installation ins System statt. Über **BlueObjects.cmd** wird der Agent für die Projekt-VM registriert. Das Startprotokoll liegt unter `Einstellungen/start.log`.

## Drittanbieter

- BlueJ 6.0.1, einschließlich des mitgelieferten Java- und JavaFX-Runtimes: [Original-Release](https://github.com/k-pet-group/BlueJ-Greenfoot/releases/tag/BLUEJ-RELEASE-6.0.1). Die Original-Lizenzdateien befinden sich im Verzeichnis `bluej`.
- ASM und ASM Commons 9.9: BSD-3-Clause; Lizenztext in `blueobjects.jar` unter `META-INF/LICENSE-ASM.txt`.
