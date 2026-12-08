# BlueObjects

BlueObjects visualisiert Java-Objekte und ihre Kommunikation live in BlueJ. Die Oberfläche folgt den lokalen Schulzeug-Designrichtlinien: ein großer, ruhiger Arbeitsbereich, wenige Bedienelemente und visuelle Zustandsanzeigen.

## Windows Portable

Die Version 0.5.0 für BlueJ 6.0.1 steht nach dem Build unter `dist/BlueObjects-Portable-0.5.0-win-x64.zip` bereit. ZIP entpacken und **BlueObjects.cmd** starten. BlueJ, JDK, JavaFX, die Erweiterung und beide Beispiele sind enthalten. Die Einstellungen und der Laufzeit-Datenaustausch bleiben im Paket. Siehe [Portable-Anleitung](portable/ANLEITUNG.md).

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

## Ausprobieren: verkettete Liste

Öffne [Liste](examples/Liste/package.bluej), übersetze die Klassen und erzeuge **ein** Objekt mit `new Liste()`. Es enthält schon drei Knoten (10, 20, 30) und einen Abschluss.

- `laenge()` läuft rekursiv durch alle Knoten bis zum Abschluss. Mit **Werte** sieht man die Rückgabewerte über die Kette zurückfließen.
- `summe()` verdeutlicht die Rückkehr aus den Methoden.
- `anhaengen(40)` fügt einen Knoten zwischen den letzten Knoten und den Abschluss.
- `vorneEinfuegen(5)` hängt einen neuen Knoten vor die bisherige Liste. Mit **Werte** sieht man dabei sowohl die Zahl als auch die kopierte Referenz auf den bisher ersten Knoten.
- `vorneEntfernen()` setzt die erste Referenz auf den Nachfolger. Der alte Knoten wird grau, wenn er keine sichtbare Wurzel mehr hat. Mit **GC** kann man die Garbage Collection anstoßen; der Knoten verschwindet erst, wenn die JVM ihn wirklich freigibt.

Das zweite Beispiel [Verleih](examples/Verleih/package.bluej) zeigt Methodenaufrufe zwischen zwei Objekten.

### Darstellung

- Objektkarten tragen die tatsächlichen Namen der BlueJ-Objektbank. Für intern entstandene Objekte werden stabile, typbezogene Namen wie `knoten1`, `knoten2` und `abschluss1` vergeben. Explizite Objektbanknamen haben Vorrang.
- Attribute und String-/Primitive-Werte stehen direkt in der Karte. Objektbeziehungen erscheinen als gerichtete Kabel.
- **Objekterzeugung:** Neue Objektkarten entstehen aus einem Plus-Symbol. Bei der Erzeugung aus einem anderen Objekt läuft ein kurzzeitiger Impuls vom Erzeuger zur neuen Karte. Das Plus im Kartenkopf kennzeichnet die Initialisierung; Konstruktoren werden nicht als vorübergehende Methoden dargestellt. Auch eine Konstruktorverkettung (`this(...)`/`super(...)`) erzeugt nur eine Karte.
- Instanzmethoden stehen unter den Attributen. Eine aktive Methode ist blau umrandet und mit einem Zahnrad markiert; wartende Methoden haben ein Pausensymbol. Die Methoden lassen sich über den Schalter in der Werkzeugleiste ausblenden.
- Ein blauer Punkt fließt bei Aufrufen zum Empfänger, ein grüner bei der Rückkehr. Bei eindeutiger Zielreferenz wird das passende Attributkabel genutzt, andernfalls eine direkte gestrichelte Verbindung.
- **Werte** ist standardmäßig aus. Eingeschaltet reist am Punkt ein Paket mit echten Parameterwerten bzw. mit dem tatsächlichen Rückgabewert. An der Ankunft bleibt das Paket kurz neben der empfangenden Karte stehen. Parameternamen stammen aus den Debug-Informationen; sonst werden `p1`, `p2` usw. angezeigt. `null` ist ein Wert; bei `void` und bei Ausnahmen gibt es kein Rückgabepaket.
- **Referenzübergabe:** Zwei Kettensymbole mit demselben Objektnamen machen den kopierten Referenzwert sichtbar. Eine temporäre violette Punktlinie zeigt auf **dieselbe** vorhandene Objektkarte, ohne eine Attributreferenz oder ein neues Objekt anzulegen. Mehr als drei Werte werden kompakt zusammengefasst; der Tooltip zeigt bis zu acht. Strings bleiben Textwerte.
- **Referenzänderungen:** Das alte Kabel wird gestrichelt und zieht sich zurück zum Anschluss; dann wächst das neue Kabel vom Attribut zum Zielobjekt. Auch vorübergehende Änderungen innerhalb genau einer Methode werden beobachtet und animiert.
- **Garbage Collection:** Karten ohne sichtbaren Pfad von der Objektbank oder einem aktiven Empfänger werden grau und gestrichelt umrandet. Der **GC**-Button fordert die Garbage Collection in der Projekt-VM an. Noch erreichbare Objekte bleiben erhalten; eine Freigabe ist nicht garantiert.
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
- Grau bedeutet nur, dass eine Instanz im **sichtbaren** Objektgraphen keine Wurzel mehr besitzt. Lokale Variablen, statische Felder, Bibliotheken oder der BlueJ-Debugger können sie weiterhin halten. Nur eine tatsächlich gelöschte schwache Referenz lässt die Karte verschwinden.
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
