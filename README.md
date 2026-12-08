# BlueObjects

BlueObjects visualisiert Java-Objekte und ihre Kommunikation live in BlueJ. Die Oberfläche folgt den lokalen Schulzeug-Designrichtlinien: ein großer, ruhiger Arbeitsbereich, wenige Bedienelemente und visuelle Zustandsanzeigen.

## Windows Portable

Die Version 0.7.0 für BlueJ 6.0.1 steht nach dem Build unter `dist/BlueObjects-Portable-0.7.0-win-x64.zip` bereit. ZIP entpacken und **BlueObjects.cmd** starten. BlueJ, JDK, JavaFX, die Erweiterung und die Beispielprojekte sind enthalten. Die Einstellungen und der Laufzeit-Datenaustausch bleiben im Paket. Siehe [Portable-Anleitung](portable/ANLEITUNG.md).

## Installation in bestehendem BlueJ 6.0.1

1. BlueJ schließen.
2. `build/blueobjects.jar` in den Erweiterungsordner kopieren:
   - Windows: `%USERPROFILE%\bluej\extensions2\`
   - Linux: `~/.bluej/extensions2/`
   - macOS: `~/Library/Preferences/org.bluej/extensions2/`
   - Alternativ für alle Benutzer: `lib/extensions2` der BlueJ-Installation.
3. BlueJ öffnen. **Werkzeuge → Live-Objektdiagramm** öffnet ein unabhängiges Fenster, das nicht dauerhaft vor BlueJ liegt.
4. Falls die Projekt-VM noch ohne Agent läuft: in BlueJ die Java-VM zurücksetzen. Dabei gehen vorhandene Objektbankobjekte verloren; das Diagramm verbindet sich automatisch neu.

Die JAR enthält den Agenten und die Erweiterung. Ein eigener Ribbon-Button steht in der öffentlichen [BlueJ-Erweiterungs-API](https://www.bluej.org/extensions/writingextensions2.html) nicht zur Verfügung.

Zum Deinstallieren BlueJ schließen, die JAR entfernen und neu starten.

## Ausprobieren mit der Kompositum-Liste

Die Portable-Version öffnet das Projekt [Liste](examples/Liste/package.bluej). Nach dem Übersetzen baut `new Liste()` die Kette `10 → 20 → 30 → Abschluss` auf. `Knoten` und `Abschluss` implementieren beide `Datenelement`.

- `summe()` addiert die Werte rekursiv. Mit **Werte** fließen die Zwischensummen zurück.
- `vorneEinfuegen(5)` setzt einen Knoten vor den bisherigen Kopf. `anhaengen(40)` reicht den Wert bis zum Abschluss weiter.
- `vorneEntfernen()` löst den ersten Knoten aus der Liste. `leeren()` setzt die Liste auf einen Abschluss. `beispielFuellen()` baut die Ausgangsliste erneut auf.

Das Projekt [Verleih](examples/Verleih/package.bluej) ist ebenfalls im Paket.

### Darstellung

- Objektkarten tragen die tatsächlichen Namen der BlueJ-Objektbank. Für intern entstandene Objekte werden stabile, typbezogene Namen wie `knoten1`, `knoten2` und `abschluss1` vergeben. Explizite Objektbanknamen haben Vorrang.
- Attribute und String-/Primitive-Werte stehen direkt in der Karte. Objektbeziehungen erscheinen als gerichtete Kabel.
- **Objekterzeugung:** Neue Objektkarten entstehen aus einem Plus-Symbol. Bei der Erzeugung aus einem anderen Objekt läuft ein kurzzeitiger Impuls vom Erzeuger zur neuen Karte. Das Plus im Kartenkopf kennzeichnet die Initialisierung; Konstruktoren werden nicht als vorübergehende Methoden dargestellt. Auch eine Konstruktorverkettung (`this(...)`/`super(...)`) erzeugt nur eine Karte.
- Instanzmethoden stehen unter den Attributen. Eine aktive Methode ist blau umrandet und mit einem Zahnrad markiert; wartende Methoden haben ein Pausensymbol. Die Methoden lassen sich über den Schalter in der Werkzeugleiste ausblenden.
- Ein blauer Punkt fließt bei Aufrufen zum Empfänger, ein grüner bei der Rückkehr. Bei eindeutiger Zielreferenz wird das passende Attributkabel genutzt, andernfalls eine direkte gestrichelte Verbindung.
- Mit **Werte** stehen Parameter und Rückgabewerte als kleine Beschriftung am Punkt. Referenzen erscheinen als violette Pfeile zur jeweiligen Objektkarte. Der Tooltip der Beschriftung zeigt weitere erfasste Werte.
- Gestrichelte Pfeile von einer Methodenreihe zeigen Objekte, die der Aufruf über Parameter oder lokale Variablen hält. Beim Zeigen auf die Reihe erscheinen die Variablennamen. Mehrere Variablen mit demselben Ziel teilen sich einen Pfeil.
- **Folgen** schwenkt und zoomt sanft auf die beteiligten Objekte. Mit dem Mausrad oder den Zoomschaltflächen lässt sich der Ausschnitt manuell ändern. Den Hintergrund ziehen verschiebt die Ansicht. Die Prozent-Schaltfläche passt alle Karten ins Fenster ein.
- Die **Pause** hält den Punkt und den beobachteten Programmablauf an einer instrumentierten Stelle an. Die Leertaste pausiert und setzt fort. Die Kamera lässt sich dabei manuell bedienen.
- **Referenzänderungen:** Das alte Kabel wird gestrichelt und zieht sich zurück zum Anschluss; dann wächst das neue Kabel vom Attribut zum Zielobjekt. Auch vorübergehende Änderungen innerhalb genau einer Methode werden beobachtet und animiert.
- **Garbage Collection:** Karten ohne sichtbaren Pfad von der Objektbank, einem Methodenempfänger oder einer beobachteten Methodenreferenz werden grau und gestrichelt umrandet. Auch wartende Aufrufe zählen. Der **GC**-Button fordert die Garbage Collection in der Projekt-VM an.
- Am Kopf lassen sich Karten verschieben; das Raster-Symbol ordnet sie automatisch entlang der Objektbeziehungen an.
- Der Tempo-Regler kontrolliert die tatsächliche Java-Ausführung. Bei `1×` dauert eine Animationsphase 750 ms. **Originaltempo** deaktiviert die Verzögerungen, lässt das Diagramm aber weiter aktualisieren. Schließen des Fensters beendet die Verzögerung sofort.

## Architektur

```
BlueJ JVM                                   Projekt-JVM
┌────────────────────┐                      ┌─────────────────────────────┐
│ JavaFX-Diagramm    │  lokale Frames   ◀── │ Agent: ASM + RuntimeTrace  │
│ Animation          │ ─ Tempo + ACK ──▶   │ Methoden und Referenzen    │
└────────────────────┘                      └──────────┬──────────────────┘
                                                      │
                                              echte Java-Objekte
```

- Die Erweiterung registriert den Agenten für zukünftige Projekt-VMs über BlueJs interne Argumentliste. Der Portable-Starter gibt die Argumente ausdrücklich mit. Ein dynamisches Attach ist nicht nötig; Schülerquellcode wird nicht verändert.
- Der ASM-Transformer beobachtet Methoden-Ein-/Austritte, die erstmalige Konstruktorinitialisierung einer Instanz und direkte Zuweisungen an Referenzattribute in Projektklassen. Die zwei Methoden des BlueJ-internen Objektbank-Adapters `ExecServer`, die Objekte registrieren und entfernen, werden für die Namensübernahme ergänzt. Es werden keine Sperren der Objektbank ausgelesen.
- Vor einer Referenzzuweisung liest der Agent bei geöffneter, verlangsamter Anzeige das alte Referenzziel; das Ereignis wird erst nach erfolgreichem Schreiben erzeugt. Strings sind dabei Werte, keine Objekte im Diagramm.
- Die Identitätsregistrierung und die zusätzlichen Objektbank-Zuordnungen verwenden schwache Referenzen. Das Diagramm hält Objekte nicht am Leben. Nach dem Garbage Collector verschwinden Knoten und ihre Verbindungen aus dem Diagramm.
- Beide VMs tauschen nur lokale, atomisch geschriebene Dateien aus. Pro Ereignis wartet der User-Thread auf die Animationsbestätigung. Heartbeats und Zeitlimits verhindern unbegrenztes Warten auf ein geschlossenes Fenster. Die reguläre Installation nutzt `~/.blueobjects/`, die Portable-Version ihren eigenen temporären Laufzeitordner.

### Grenzen

- Kompiliert für BlueJ 6.0.1 und Java 21. Die ursprüngliche portable Variante wurde auf Windows mit verbundener Projekt-VM gestartet.
- Maximal 60 Objekte, 20 Felder und 40 deklarierte Methoden pro Objekt pro Frame. Bibliotheksobjekte und Arrays erscheinen als Typ bzw. Länge, nicht als vollständige Diagrammobjekte.
- Die Aufrufereignisse kommen aus der echten Ausführung. Der Weg über ein Attribut wird anhand der aktuellen Objektbeziehungen abgeleitet; bei echten Aliasen oder lokalen Variablen ist das im Quellcode verwendete Attribut nicht allgemein beweisbar.
- Wertpakete gibt es in den Animationsstufen für instrumentierte Aufrufe, Rückgaben und den zuerst beobachteten Konstruktorrumpf. **Originaltempo** erzeugt keine Wertpakete. Bibliotheksreferenzen erhalten eine Identitätsmarke, aber keine eigene Objektkarte.
- Direkte Attributzuweisungen sind animiert. Referenzänderungen über nicht instrumentierte Bibliotheken, Reflection oder Arrays erscheinen in regulären Momentaufnahmen, ohne eigene Zuweisungsanimation.
- Grau zeigt fehlende Erreichbarkeit im **sichtbaren** Objektgraphen. Der Agent liest Referenzvariablen an Aufruf- und Referenzzuweisungsgrenzen. Lokale Variablen benötigen Debug-Informationen. Statische Felder, Bibliotheken und der BlueJ-Debugger können weitere Referenzen halten. Die Karte verschwindet, sobald die schwache Referenz gelöscht ist.
- Verzögert wird an Methoden- und Referenzzuweisungsgrenzen, nicht nach jeder Anweisung. Beobachtung kann das Timing zeitkritischen nebenläufigen Codes beeinflussen. Konstruktoren werden erst nach der Initialisierung des Empfängers instrumentiert.

## Build

Benötigt werden JDK 21+, `lib` einer BlueJ-6-Installation (BlueJ und JavaFX) und [ASM 9.9](https://central.sonatype.com/artifact/org.ow2.asm/asm/9.9) sowie [ASM Commons 9.9](https://central.sonatype.com/artifact/org.ow2.asm/asm-commons/9.9) im Verzeichnis `ASM_DIR`.

```bash
export JAVA_HOME=/path/to/jdk-21
export BLUEJ_LIB=/path/to/bluej/lib
export ASM_DIR=/path/to/asm-jars
./build.sh
./test.sh
python3 portable/build.py --jdk "$JAVA_HOME"
# oder mit einem vorhandenen offiziellen BlueJ-ZIP:
python3 portable/build.py --jdk "$JAVA_HOME" --bluej-zip /pfad/BlueJ-windows-6.0.1.zip
```

Der Integrationstest startet eine JVM mit separatem Projekt-Klassenlader, `-javaagent` und `-Xverify:all`. Er prüft Identität, Objektnamen der Objektbank, automatische Namen, Methodenliste, String-Werte, Aufruf und Rückkehr, Ausnahmebehandlung, Attributänderungen, temporäre Referenzänderungen, eine separate Erzeugung pro Instanz trotz Konstruktorverkettung, stabile Methodenlisten während der Initialisierung, zuschaltbare echte Parameter- und Rückgabewerte mit korrekter Referenzidentität, gerichtete Erreichbarkeit einschließlich unerreichbarer Zyklen, manuell angeforderte Garbage Collection, ursprüngliches Tempo und Freigabe des Threads beim Schließen.

ASM wird unter der [BSD-3-Clause-Lizenz](https://asm.ow2.io/LICENSE.txt) mitgeliefert, siehe [Lizenztext](licenses/ASM.txt).
