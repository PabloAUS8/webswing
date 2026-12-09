# Web Swing: mod de Minecraft (Fabric 26.1.2)

Mantené **R** en el aire para lanzar una telaraña y columpiarte. Soltá la tecla para lanzarte hacia adelante y arriba. Apretá R otra vez en pleno vuelo para encadenar otra telaraña. No recibís daño por caída mientras te columpiás.

La tecla se cambia en Opciones > Controles > Web Swing.

## Cómo obtener el .jar (gratis, sin programar)

1. Creá una cuenta gratuita en https://github.com
2. Arriba a la derecha tocá **+** y luego **New repository**. Ponele un nombre (por ejemplo `webswing`), dejalo en **Public** y tocá **Create repository**.
3. En la página del repositorio nuevo tocá el enlace **uploading an existing file**.
4. Descomprimí el zip en tu PC y arrastrá **todo el contenido de la carpeta** (no la carpeta en sí) a la ventana de GitHub. Tiene que incluir la carpeta oculta `.github`; si tu sistema no la muestra, activá "mostrar archivos ocultos" (en Windows: pestaña Vista > Elementos ocultos).
5. Abajo tocá **Commit changes**.
6. Andá a la pestaña **Actions**. Si te pide habilitarlas, aceptá. Vas a ver "Compilar mod" corriendo. Tarda unos minutos.
7. Cuando aparezca una tilde verde, entrá a esa ejecución y abajo, en **Artifacts**, descargá **webswing-mod**. Viene en un zip: adentro está el `.jar`.
8. Si aparece una cruz roja, entrá a la ejecución, copiá el mensaje de error y pegáselo a Claude para que lo corrija.

## Cómo usarlo en Minecraft

1. Instalá Fabric Loader para Minecraft 26.1.2 desde https://fabricmc.net/use/installer/ (necesitás Java 25).
2. Descargá Fabric API 0.150.0+26.1.2 desde Modrinth y ponelo en la carpeta `mods`.
3. Poné el `.jar` de Web Swing en esa misma carpeta `mods`.
4. Abrí Minecraft con el perfil de Fabric.

Para probarlo, buscá un lugar con edificios o árboles altos: la telaraña necesita un bloque al menos 3 bloques por encima de tu cabeza.

## Ajustar la sensación

Los números están al principio de `SwingPhysics.java` (velocidad máxima, empujón, impulso al soltar) y de `WebSwingClient.java` (alcance, ángulos). Probá cambiar de a uno.
