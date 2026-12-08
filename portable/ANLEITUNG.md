# BlueObjects 0.6.0 für BlueJ 6.0.1 (Windows, x64)

1. Das ZIP vollständig in einen beschreibbaren Ordner entpacken.
2. **BlueObjects.cmd** starten. Eine separate Java-Installation und Administratorrechte sind nicht nötig.
3. Das Projekt **Kompositum** übersetzen und auf der Klasse `Dateibaum` mit `new Dateibaum()` den Beispielbaum erzeugen.
4. Über **Werkzeuge → Live-Objektdiagramm** die Ansicht öffnen. Für die Vorführung **Werte** einschalten.

| Methode | Was dabei sichtbar wird |
| --- | --- |
| `gesamtgroesse()` | Ordner fragen ihre Einträge nach der Größe. Die Zahlen fließen zurück. |
| `dateiHinzufuegen(25)` | Ein violetter Pfeil zeigt auf den bisherigen Baum, während seine Referenz übergeben wird. |
| `grossesBeispiel()` | Ein tieferer Baum entsteht. |
| `kleinesBeispiel()` | Der kleine Beispielbaum wird erneut aufgebaut. |

**Folgen** bewegt die Kamera mit der Aktion. Mit dem Mausrad, **+** und **−** lässt sich zoomen. Ziehen am freien Hintergrund verschiebt den Ausschnitt. Die Prozent-Schaltfläche zeigt wieder alle Karten. **Folgen** kann nach manueller Navigation erneut eingeschaltet werden.

Die Pause-Schaltfläche oder **Leertaste** hält die Animation und den beobachteten Programmablauf am nächsten instrumentierten Punkt an. Der Ausschnitt bleibt dabei manuell bedienbar.

Über **Projekt öffnen** sind auch **Liste** und **Verleih** verfügbar. In **Projekt.txt** lässt sich ein anderer Startordner eintragen. Einstellungen und Laufzeitdaten liegen im Ordner **Einstellungen**. Das Startprotokoll steht unter `Einstellungen/start.log`.

## Drittanbieter

- BlueJ 6.0.1 einschließlich Java und JavaFX. Lizenzdateien im Verzeichnis `bluej`. [Original-Release](https://github.com/k-pet-group/BlueJ-Greenfoot/releases/tag/BLUEJ-RELEASE-6.0.1)
- ASM und ASM Commons 9.9 unter BSD-3-Clause. Lizenztext in `blueobjects.jar` unter `META-INF/LICENSE-ASM.txt`.
