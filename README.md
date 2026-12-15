# BlueObjects

BlueObjects zeigt live in BlueJ, wie Java-Objekte zusammenarbeiten.

<table>
  <thead>
    <tr>
      <th scope="col" align="left" width="50%">Objektdiagramm</th>
      <th scope="col" align="left" width="50%">Sequenzdiagramm</th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td><a href="docs/media/methodenfluss.gif"><img src="docs/media/methodenfluss.gif" width="100%" alt="Im animierten Objektdiagramm wandern Aufrufe entlang der Referenzen durch die verkettete Liste."></a></td>
      <td><a href="docs/media/aufrufsequenz.gif"><img src="docs/media/aufrufsequenz.gif" width="100%" alt="Im animierten Sequenzdiagramm wachsen Aktivierungsbalken und Rückgabewerte erscheinen an den Pfeilen."></a></td>
    </tr>
    <tr>
      <td>Welche Objekte sind verbunden und über welche Referenz läuft der Aufruf?</td>
      <td>Wer ruft wen auf und welche Werte kommen zurück?</td>
    </tr>
  </tbody>
</table>

Beide Ansichten zeigen den Aufruf `summe()` aus der Beispielliste. Du kannst die Ausführung verlangsamen, pausieren und mit **F8** schrittweise verfolgen. Ein Klick auf eine Vorschau öffnet sie in voller Größe.

## Kurze Vorführungen

<details>
<summary>Sequenzdiagramm · Umschalten, pausieren und weitersteppen</summary>

Mitten in `summe()` wechselt die Ansicht zu **Sequenz**. Pfeile und wachsende Aktivierungsbalken zeigen die Aufrufkette. **Pause** hält die Anzeige an und **Schritt** setzt sie fort.

![BlueObjects wechselt vom Objekt- zum Sequenzdiagramm. Die Aufrufe werden nach der Pause schrittweise fortgesetzt und die Rückgabewerte erscheinen an den Pfeilen.](docs/media/sequenzdiagramm.gif)

</details>

<details>
<summary>Objektlebenszyklus · Einfügen, entfernen und freigeben</summary>

`vorneEinfuegen(5)` erzeugt einen neuen Listenkopf. Nach `vorneEntfernen()` und einer beobachteten Garbage Collection endet seine Lebenslinie mit einem Kreuz.

![Im Objektdiagramm erscheint ein neuer Listenknoten. Nach seiner Entfernung zeigt die Sequenzansicht ein Kreuz auf seiner Lebenslinie.](docs/media/objektlebenszyklus.gif)

</details>

## Installation in BlueJ 6.0.1

1. [**blueobjects.jar** herunterladen](https://github.com/fischerscode/blueobjects/releases/latest/download/blueobjects.jar) und BlueJ schließen. Die JAR enthält die Erweiterung und ihren Agenten.
2. Die JAR in den persönlichen Erweiterungsordner kopieren. Lege den Ordner bei Bedarf an.

   | System | Persönlicher Erweiterungsordner |
   | --- | --- |
   | Windows | `%USERPROFILE%\bluej\extensions2` |
   | Linux | `~/.bluej/extensions2/` |
   | macOS | `~/Library/Preferences/org.bluej/extensions2/` |

3. BlueJ starten und ein Projekt öffnen. **Werkzeuge → Live-Diagramme** öffnet BlueObjects.
4. Falls das Diagramm auf die Projekt-VM wartet, in BlueJ die **Java-VM zurücksetzen**. Dabei wird die Objektbank geleert. Anschließend wieder ein Objekt erzeugen.

Zum Deinstallieren BlueJ schließen, die JAR aus dem Erweiterungsordner entfernen und BlueJ neu starten. [BlueJ-Dokumentation zur Installation von Erweiterungen](https://www.bluej.org/extensions/extensions2.html)

Für einen USB-Stick kannst du das offizielle Windows-Standalone-ZIP von BlueJ 6.0.1 entpacken und `blueobjects.jar` dort in `bluej/lib/extensions2/` kopieren. [Offizielle BlueJ-Downloads](https://www.bluej.org/versions.html)

## Ausprobieren mit der Kompositum-Liste

BlueObjects funktioniert mit deinem bestehenden Projekt. Für die Unterrichtsvorführung kannst du den Repository-Quellcode herunterladen und den Ordner [`examples/Liste`](examples/Liste) in BlueJ öffnen. Nach dem Übersetzen baut `new Liste()` die Kette `10 → 20 → 30 → Abschluss` auf. `Knoten` und `Abschluss` implementieren beide `Datenelement`.

- `summe()` addiert die Werte rekursiv. Mit **Werte** werden die Zwischensummen am Rückpfeil oder am Animationspunkt angezeigt.
- `vorneEinfuegen(5)` setzt einen Knoten vor den bisherigen Kopf. `anhaengen(40)` reicht den Wert bis zum Abschluss weiter.
- `einfuegenUndVergleichen(5)` hält den bisherigen Kopf in `alterKopf`. Danach berechnet die Methode die Summe einmal über diesen Alias und einmal über das aktualisierte Feld `erstes`. Bei der Ausgangsliste ergibt sich `60 → 65`.
- `vorneEntfernen()` löst den ersten Knoten aus der Liste. `leeren()` setzt die Liste auf einen Abschluss. `beispielFuellen()` baut die Ausgangsliste erneut auf.

Das zweite Beispiel im Repository ist [Verleih](examples/Verleih).

### Zwischen Objekten und Sequenz wechseln

1. Erzeuge in BlueJ eine `Liste` und starte `summe()`. In **Objekte** kannst du verfolgen, über welches Attribut jeweils der nächste Knoten erreicht wird.
2. Wechsle zu **Sequenz**. Lies den Ablauf von oben nach unten. Durchgezogene Pfeile führen zu den Empfängern, die übergebenen Werte stehen in der Klammer. Gestrichelte Pfeile mit `0`, `30`, `50`, `60` und `60` zeigen die Rückgaben. Rückkehrpfeile ohne Wert stehen ohne Beschriftung. Die Balken reichen vom Aufruf bis zur Rückkehr.
3. Wähle eine Nachricht aus und öffne bei Bedarf **Code → Codezeile der Auswahl zeigen**. Mit **Folgen** springst du wieder zur neuesten Nachricht. **Werte** blendet Parameter und Rückgabewerte ein oder aus. Die **Legende** erklärt die Zeichen der aktuellen Ansicht.

Die Nachrichten wandern zum Empfänger. Beim Eintreffen wächst der Aktivierungsbalken. Äußere Balken wachsen bei verschachtelten Aufrufen mit, bis ihre eigene Methode zurückkehrt. **Folgen** führt den Ausschnitt weich nach. **Pause** hält die Bewegung an, und **F8** führt sie schrittweise fort. Über **Diagrammoptionen → Animationen** kannst du neue Nachrichten und Balken sofort vollständig anzeigen lassen.

Mit **−**, **+** oder **Strg + Mausrad** (**⌘ + Mausrad** auf macOS) änderst du die Größe des Sequenzdiagramms. Die Prozent-Schaltfläche passt es an die Fensterbreite an. **Folgen** hält den Ausschnitt am unteren Rand und führt horizontal zur Karte des Empfängers.

Bei einer beobachteten Garbage Collection endet die Lebenslinie des freigegebenen Objekts mit einem Kreuz. Mit **GC** kannst du die JVM in beiden Ansichten um eine Speicherbereinigung bitten. Der Zeitpunkt der tatsächlichen Freigabe hängt von der JVM ab.

Der Sequenzverlauf wächst auch in der Objektansicht und hält bis zu 160 Nachrichten. Mit **Diagrammoptionen → Verlauf leeren** beginnst du eine neue Aufzeichnung. Eine neu gestartete Projekt-VM oder ein neuer Klassenlader beim Kompilieren beginnt ebenfalls einen neuen Verlauf. Bei **Originaltempo** im laufenden Betrieb werden nur Objektzustände übertragen. Nach dem Wechsel in ein langsameres Tempo oder in die Pause markiert das Diagramm die unterbrochene Aufzeichnung.

### Darstellung

- Objektkarten tragen die tatsächlichen Namen der BlueJ-Objektbank. Für intern entstandene Objekte werden stabile, typbezogene Namen wie `knoten1`, `knoten2` und `abschluss1` vergeben. Explizite Objektbanknamen haben Vorrang.
- Attribute und String-/Primitive-Werte stehen direkt in der Karte. Objektbeziehungen erscheinen als gerichtete Kabel.
- Benachbarte Pfeile suchen freie Spuren. Mehrere Referenzen auf dieselbe Karte können an verschiedenen Stellen ankommen. Bei engem Platz bleiben kurze Kreuzungen möglich.
- **Objekterzeugung:** Beim Initialisieren zeigt ein kleiner Kreis für `this` auf die neue Karte. Erst nach erfolgreichem Abschluss zeigt eine violette Raute den Referenzwert des `new`-Ausdrucks. Bei der Zuweisung übernimmt der tatsächliche Speicherplatz den Pfeil. Das Objektbanksymbol erscheint beim Eintragen in BlueJ. Konstruktoraufrufe über `this(...)` oder `super(...)` gehören zur selben Karte.
- Instanzmethoden stehen unter den Attributen. Eine aktive Methode ist blau umrandet und mit einem Zahnrad markiert; wartende Methoden haben ein Pausensymbol. **Methoden** schaltet die Methodenzeilen direkt ein oder aus.
- Ein blauer Punkt fließt zum Empfänger. Sein Weg folgt dem tatsächlich gelesenen Feld oder der lokalen Variable, auch bei Aufrufen mit Argumenten. Wo die Herkunft offenbleibt, zeigt ein neutraler Weg den Aufruf zwischen den beteiligten Karten. Die Rückkehr verbindet die Methodenreihen über einen Weg außerhalb der Karten.
- Eine violette Raute begleitet den Aufruf, wenn er Referenzwerte übergibt. Ist ein gelesener Speicherplatz belegt und weiterhin im Diagramm vorhanden, wird sein Anschluss kurz markiert. Bei mehreren Zielen genügt zunächst je ein Zielring. Beim Zeigen auf eine markierte Karte erscheint der zugehörige Pfeil mit den Parameternamen im Tooltip. Nach der Ankunft zeigen die Parameterpfeile zu diesen Karten. **Werte** blendet zusätzlich kleine Beschriftungen für primitive Werte und Strings ein.
- Gestrichelte Pfeile zeigen beobachtete Referenzen aus Parametern und lokalen Variablen. Beim Wechsel in einen verschachtelten Aufruf bleiben die Pfeile der wartenden Methode an ihrem Platz und werden dezenter. Beim Zeigen auf die Methodenreihe erscheinen die Variablennamen.
- **Folgen** schwenkt und zoomt sanft auf die beteiligten Objekte. Mit dem Mausrad oder den Zoomschaltflächen lässt sich der Ausschnitt manuell ändern. Den Hintergrund ziehen verschiebt die Ansicht. Die Prozent-Schaltfläche passt alle Karten ins Fenster ein.
- **Pause** oder **Leertaste** hält die Ausführung an einer beobachteten Stelle. **Schritt** oder **F8** zeigt das nächste beobachtete Ereignis und hält danach wieder an. Wurde mitten in einer Animation pausiert, zeigt der erste Klick den aktuellen Schritt zu Ende.
- Beim Pausieren und Weitersteppen wird die Quellzeile in bereits geöffneten Java-Editoren markiert. **Code → Aktuelle Codezeile zeigen** holt einmalig die passende Datei nach vorne. **Code → Editor automatisch nachführen** übernimmt das für alle Schritte, bis das Diagramm geschlossen wird. Bei `einfuegenUndVergleichen(5)` markiert BlueJ die Aufrufstellen von `alterKopf.summe()` und `erstes.summe()`. **F8** lässt sich während der Pause auch im markierten Editor verwenden.
- **Legende** blendet die Pfeiltypen, Symbole und ihre Bedeutung neben dem Diagramm ein. **Escape** schließt die Legende.
- **Referenzänderungen:** Beim Schreiben löst sich das alte Kabel vom Attribut. Der neue Pfeil zeigt sofort auf sein Ziel und wird als feste Verbindung hervorgehoben. Auch vorübergehende Änderungen innerhalb einer Methode werden beobachtet.
- **Garbage Collection:** Karten ohne sichtbaren Pfad von der Objektbank, einem Methodenempfänger oder einer beobachteten Methodenreferenz werden grau und gestrichelt umrandet. Auch wartende Aufrufe zählen. Der **GC**-Button fordert die Garbage Collection in der Projekt-VM an.
- **Kompilieren:** Sobald BlueJ den Projekt-Klassenlader ersetzt und die Objektbank leert, zeigt das Diagramm die neue Ausführung.
- Am Kopf lassen sich Karten verschieben. **Diagrammoptionen → Objekte automatisch anordnen** sortiert sie entlang der Objektbeziehungen.
- Der Tempo-Regler kontrolliert die tatsächliche Java-Ausführung. Bei `1×` dauert eine Animationsphase 750 ms. **Originaltempo** deaktiviert die Verzögerungen, lässt das Diagramm aber weiter aktualisieren. Schließen des Fensters beendet die Verzögerung sofort.

## Architektur

```
BlueJ JVM                                   Projekt-JVM
┌────────────────────┐                      ┌─────────────────────────────┐
│ Objekte · Sequenz  │  lokale Frames   ◀── │ Agent: ASM + RuntimeTrace  │
│ Animation          │ ─ Tempo + ACK ──▶   │ Methoden und Referenzen    │
└────────────────────┘                      └──────────┬──────────────────┘
                                                      │
                                              echte Java-Objekte
```

- Die Erweiterung registriert den Agenten für zukünftige Projekt-VMs über BlueJs interne Argumentliste. Der Portable-Starter gibt die Argumente ausdrücklich mit. Ein dynamisches Attach ist nicht nötig; Schülerquellcode wird nicht verändert.
- Der ASM-Transformer beobachtet Methoden-Ein-/Austritte, entweichende Ausnahmen, Konstruktoren, den Ergebniswert von `new` sowie direkte Zuweisungen an Referenzattribute und lokale Referenzvariablen. Die Operandenanalyse bestimmt für Aufrufe, an welchen Lesestellen Empfänger und Argumente geladen wurden. Die BlueJ-Laufzeit `ExecServer` meldet die Registrierung, Entfernung und das Leeren der Objektbank beim Wechsel des Klassenladers.
- Vor einer Referenzzuweisung liest der Agent bei geöffneter, verlangsamter Anzeige das alte Referenzziel; das Ereignis wird erst nach erfolgreichem Schreiben erzeugt. Strings sind dabei Werte, keine Objekte im Diagramm.
- Die Identitätsregistrierung und die zusätzlichen Objektbank-Zuordnungen verwenden schwache Referenzen. Das Diagramm hält Objekte nicht am Leben. Nach dem Garbage Collector verschwinden Knoten und ihre Verbindungen aus dem Diagramm.
- Beide VMs tauschen nur lokale, atomisch geschriebene Dateien aus. Pro Ereignis wartet der User-Thread auf die Animationsbestätigung. Heartbeats und Zeitlimits verhindern unbegrenztes Warten auf ein geschlossenes Fenster. Die reguläre Installation nutzt `~/.blueobjects/`, die Portable-Version ihren eigenen temporären Laufzeitordner.

### Grenzen

- Kompiliert für BlueJ 6.0.1 und Java 21. Die ursprüngliche portable Variante wurde auf Windows mit verbundener Projekt-VM gestartet.
- Maximal 60 Objekte, 20 Felder und 40 deklarierte Methoden pro Objekt pro Frame. Bibliotheksobjekte und Arrays erscheinen als Typ bzw. Länge, nicht als vollständige Diagrammobjekte.
- Ein Empfängerpfad setzt eine eindeutig bestimmbare Lesestelle und eine sichtbare passende Bindung voraus. Bedingte Ausdrücke mit mehreren möglichen Quellen, fertige Methodenergebnisse und Bibliotheksübergänge können einen neutralen Aufrufweg ergeben.
- Quellzeilen stammen aus der Zeilentabelle des kompilierten Java-Codes. Ein geänderter Quelltext muss für aktuelle Markierungen übersetzt sein. Mehrere Ereignisse können dieselbe Zeile haben.
- Wertpakete gibt es in den Animationsstufen für instrumentierte Aufrufe, Rückgaben und den zuerst beobachteten Konstruktorrumpf. **Originaltempo** erzeugt keine Wertpakete. Bibliotheksreferenzen erhalten eine Identitätsmarke, aber keine eigene Objektkarte.
- Die Sequenz zeigt die beobachteten Aufrufe im Projektcode. Aufrufe von außerhalb des beobachteten Codes beginnen bei **Extern**, beobachtete statische Methoden bei ihrer Klasse. Konstruktorverkettung erzeugt eine Lebenslinie für die gemeinsame Instanz. Der Rückpfeil einer Erzeugung erscheint, wenn das Ergebnis des `new`-Ausdrucks beobachtet wurde.
- Direkte Attributzuweisungen sind animiert. Referenzänderungen über nicht instrumentierte Bibliotheken, Reflection oder Arrays erscheinen in regulären Momentaufnahmen, ohne eigene Zuweisungsanimation.
- Grau zeigt fehlende Erreichbarkeit im **sichtbaren** Objektgraphen. Für lokale Variablen werden Debug-Informationen benötigt. Statische Felder, Bibliotheken und der BlueJ-Debugger können weitere Referenzen halten. Bei einer Freigabe durch die JVM verschwindet die Karte.
- Verzögert wird an Methoden- und Referenzzuweisungsgrenzen, nicht nach jeder Anweisung. Beobachtung kann das Timing zeitkritischen nebenläufigen Codes beeinflussen. Konstruktoren werden erst nach der Initialisierung des Empfängers instrumentiert.

## Build

Benötigt werden JDK 21+, `lib` einer BlueJ-6-Installation (BlueJ und JavaFX) und die vier ASM-JARs `asm`, `asm-commons`, `asm-tree` und `asm-analysis` in Version 9.9 im Verzeichnis `ASM_DIR`. [ASM](https://asm.ow2.io/)

```bash
export JAVA_HOME=/path/to/jdk-21
export BLUEJ_LIB=/path/to/bluej/lib
export ASM_DIR=/path/to/asm-jars
./build.sh
./test.sh
examples/test.sh
python3 release/build.py
```

Die Release-Datei `blueobjects.jar` liegt anschließend unter `dist/release-v<Version>/`. Die Versionsnummer steht in [VERSION](VERSION). Der Text für den GitHub-Release steht in [release/NOTES.md](release/NOTES.md).

Der Integrationstest startet eine JVM mit separatem Projekt-Klassenlader, `-javaagent` und `-Xverify:all`. Er prüft Identität, Objektnamen der Objektbank, automatische Namen, Methodenliste, String-Werte, Aufruf und Rückkehr, Ausnahmebehandlung, Attributänderungen, temporäre Referenzänderungen, eine separate Erzeugung pro Instanz trotz Konstruktorverkettung, stabile Methodenlisten während der Initialisierung, zuschaltbare echte Parameter- und Rückgabewerte mit korrekter Referenzidentität, gerichtete Erreichbarkeit einschließlich unerreichbarer Zyklen, manuell angeforderte Garbage Collection, ursprüngliches Tempo und Freigabe des Threads beim Schließen.

ASM wird unter der [BSD-3-Clause-Lizenz](https://asm.ow2.io/LICENSE.txt) mitgeliefert, siehe [Lizenztext](licenses/ASM.txt).

### GitHub-Release

Der [Workflow](.github/workflows/build.yml) baut und testet die JAR bei Pull Requests und Pushes auf `main`. Ein gepushter Versions-Tag führt dieselben Tests aus und erstellt bei Erfolg einen Release-Entwurf mit der JAR.

1. Die Version in `VERSION` und den Text in `release/NOTES.md` aktualisieren.
2. Den vorgesehenen Commit auf GitHub bereitstellen und den passenden Tag pushen.

   ```bash
   version=$(cat VERSION)
   git tag -a "v$version" -m "BlueObjects $version"
   git push origin main "v$version"
   ```

3. Den Entwurf und seine JAR unter **Releases** prüfen und veröffentlichen.

### Windows Portable

Für Windows x64 lässt sich zusätzlich ein separates Portable-Paket bauen. Es enthält BlueJ, JDK, JavaFX und BlueObjects. Nach dem Entpacken startet **BlueObjects.cmd** BlueJ. Öffne anschließend ein eigenes Projekt. [Portable-Anleitung](portable/ANLEITUNG.md)

```bash
python3 portable/build.py --jdk "$JAVA_HOME"
# Alternativ mit dem zuvor heruntergeladenen offiziellen BlueJ-ZIP
python3 portable/build.py --jdk "$JAVA_HOME" --bluej-zip /pfad/BlueJ-windows-6.0.1.zip
```
