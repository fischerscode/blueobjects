# BlueObjects 1.1.3 für BlueJ 6.0.1 (Windows, x64)

1. Das ZIP vollständig in einen beschreibbaren Ordner entpacken.
2. **BlueObjects.cmd** starten. Eine separate Java-Installation und Administratorrechte sind nicht nötig.
3. Das Projekt **Liste** übersetzen und auf der Klasse `Liste` mit `new Liste()` die Kette `10 → 20 → 30 → Abschluss` erzeugen.
4. Über **Werkzeuge → Live-Objektdiagramm** die Ansicht öffnen. Für die Vorführung **Werte** einschalten.

| Methode | Was dabei sichtbar wird |
| --- | --- |
| `summe()` | Jeder Knoten fragt seinen Nachfolger. Die Teilsummen fließen zurück. |
| `vorneEinfuegen(5)` | Der bisherige Kopf wird an den neuen Knoten übergeben. |
| `anhaengen(40)` | Der Aufruf wandert bis zum Abschluss und fügt dort einen neuen Knoten ein. |
| `einfuegenUndVergleichen(5)` | Der Aufruf über `alterKopf` summiert die alte Kette. Der Aufruf über `erstes` startet am neuen Kopf. Bei der Ausgangsliste ergibt sich `60 → 65`. |
| `vorneEntfernen()` | Der Pfeil der Liste wechselt zum nächsten Knoten. |
| `beispielFuellen()` | Die Ausgangsliste wird wieder aufgebaut. |

Bei `vorneEinfuegen(5)` bleibt der alte Kopf sichtbar. Der Konstruktor erhält eine Kopie dieser Referenz und speichert sie in `nachfolger`. Die violette Raute zeigt dann das Ergebnis von `new`, bis `erstes` die Referenz auf den neuen Knoten übernimmt. Die Referenzpfeile sind auch bei ausgeschaltetem **Werte** sichtbar.

Gestrichelte Pfeile an Methoden zeigen Parameter und lokale Variablen. Während eines verschachtelten Aufrufs bleiben die Pfeile der wartenden Methode dezent sichtbar. Zeige auf eine Methodenreihe, um die Variablennamen zu sehen. Wenn BlueJ beim Übersetzen die Objektbank leert, leert sich auch die bisherige Ansicht.

Der blaue Punkt folgt dem beobachteten Empfängerpfeil. Die kleine violette Raute begleitet eine Referenzübergabe. Bei mehreren Referenzwerten kannst du auf eine markierte Zielkarte zeigen, um den einzelnen Parameterpfeil zu sehen.

**Folgen** bewegt die Kamera mit der Aktion. Mit dem Mausrad, **+** und **−** lässt sich zoomen. Ziehen am freien Hintergrund verschiebt den Ausschnitt. Die Prozent-Schaltfläche zeigt wieder alle Karten. **Folgen** kann nach manueller Navigation erneut eingeschaltet werden.

Drücke vor dem Aufruf **Pause** oder **Leertaste**. Mit **Schritt** oder **F8** gehst du dann von Ereignis zu Ereignis. Bei `vorneEinfuegen(5)` kannst du am Konstruktor mit `this`, am Ergebnis von `new` und an der Zuweisung zu `erstes` anhalten.

Ein bereits geöffneter Java-Editor markiert die Zeile des gezeigten Ereignisses. Über **Code → Aktuelle Codezeile zeigen** holst du die passende Datei einmalig nach vorne. Mit **Code → Editor automatisch nachführen** wechselt BlueJ bei Bedarf zur passenden Datei, bis du das Diagramm schließt. Bei `einfuegenUndVergleichen(5)` zeigt die Markierung, welcher der beiden Ausdrücke den Aufruf auslöst. **F8** funktioniert im Diagramm und im markierten Editor. Mit **Legende** blendest du die Zeichen und Pfeile ein.

Über **Projekt öffnen** ist auch **Verleih** verfügbar. In **Projekt.txt** lässt sich ein anderer Startordner eintragen. Einstellungen und Laufzeitdaten liegen im Ordner **Einstellungen**. Das Startprotokoll steht unter `Einstellungen/start.log`.

## Drittanbieter

- BlueJ 6.0.1 einschließlich Java und JavaFX. Lizenzdateien im Verzeichnis `bluej`. [Original-Release](https://github.com/k-pet-group/BlueJ-Greenfoot/releases/tag/BLUEJ-RELEASE-6.0.1)
- ASM, ASM Commons, ASM Tree und ASM Analysis 9.9 unter BSD-3-Clause. Lizenztext in `blueobjects.jar` unter `META-INF/LICENSE-ASM.txt`.
