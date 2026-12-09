# BlueObjects Portable für BlueJ 6.0.1 (Windows x64)

1. Das Portable-ZIP vollständig in einen beschreibbaren Ordner entpacken.
2. **BlueObjects.cmd** starten. Das Paket bringt Java mit und öffnet BlueJ beim ersten Start ohne Projekt.
3. In BlueJ über **Projekt → Projekt öffnen** einen Projektordner auswählen. Die Beispielprojekte **Liste** und **Verleih** gibt es als separates **BlueObjects-Beispiele-<Version>.zip**.
4. Das Projekt übersetzen, ein Objekt erzeugen und über **Werkzeuge → Live-Objektdiagramm** das Diagramm öffnen.

Wenn BlueJ beim Start automatisch ein bestimmtes Projekt öffnen soll, lege neben `BlueObjects.cmd` eine Datei `Projekt.txt` an. Schreibe den Ordnernamen oder den vollständigen Pfad zum Projekt in die erste Zeile. Einstellungen und Laufzeitdaten liegen im Ordner **Einstellungen**. Das Startprotokoll steht unter `Einstellungen/start.log`.

## Drittanbieter

- BlueJ 6.0.1 einschließlich Java und JavaFX. Lizenzdateien im Verzeichnis `bluej`. [Original-Release](https://github.com/k-pet-group/BlueJ-Greenfoot/releases/tag/BLUEJ-RELEASE-6.0.1)
- ASM, ASM Commons, ASM Tree und ASM Analysis 9.9 unter BSD-3-Clause. Lizenztext in `blueobjects.jar` unter `META-INF/LICENSE-ASM.txt`.
