#!/bin/sh
# Requer JDK 9 ou superior
cd "$(dirname "$0")" && rm -rf build && mkdir -p build/web && cp web/* build/web/ &&
javac --release 8 -encoding UTF-8 -d build src/br/com/itsingular/propostas/*.java &&
jar cfe leitor-propostas.jar br.com.itsingular.propostas.Main -C build . && rm -rf build && echo "Gerado: leitor-propostas.jar"
