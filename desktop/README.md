# Mellow para escritorio

Instala el `.exe` en Windows x64 o da permiso de ejecución al `.AppImage` en Linux x64. La compilación de las tres plataformas y los instaladores están en GitHub Actions y Releases del repositorio.

**Añadir archivos** y **Carpeta** incorporan audio local. Mellow lee el título, el artista y la portada embebida y guarda la biblioteca, los favoritos y la posición en el perfil del sistema operativo.

**Importar playlist de Android** abre el JSON exportado por Mellow. Las canciones se vinculan a los archivos locales por título, artista y duración cuando hay una coincidencia inequívoca. Las demás aparecen pendientes hasta añadir los archivos correspondientes. Esta edición de escritorio trabaja con una biblioteca local.

Para desarrollo usa Node.js 24, `npm ci`, `npm test` y `npm start` desde este directorio.
