# Fichero: build-plesk-package.py
# Autor: Codigo Norte
# Descripción: Empaqueta src/web para Plesk en .dist/ sin credenciales privadas ni dependencias instaladas.
# Fecha: 2026-09-25
# Copyright (c) 2026 Codigo Norte

"""Genera una carpeta Plesk sin secretos ni documentación, sin sobrescribir."""

import argparse
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / "src" / "web"

# ----------------------------------------------------------------
#
# deploy_files() --> Text
#
# ----------------------------------------------------------------
def deploy_files():
    """Lista explícita de código y recursos; no recorre configuración privada."""
    for path in sorted(WEB.iterdir()):
        if path.is_file() and (
            path.suffix in {".html", ".css", ".js", ".php"}
            or path.name in {".htaccess", "composer.json", "composer.lock"}
        ):
            yield path
    for path in sorted((WEB / "assets").rglob("*")):
        if path.is_file() and path.suffix.lower() in {
            ".png", ".jpg", ".jpeg", ".webp", ".svg", ".glb", ".hdr", ".ico",
        }:
            yield path
    license_file = WEB / "assets" / "model-viewer-LICENSE.txt"  # opcional: no está en todas las copias
    if license_file.is_file():
        yield license_file
    for name in (
        "Logica.php", "AuthCore.php", "AeriqCore.php", "AeriqHttp.php", "AeriqMail.php", "Avisos.php", "SensorLink.php", "Asistente.php", "AsistenteGuias.php", "AsistenteEjemplos.php", "AsistenteConfig.example.php", "SDBaseDatos.example.php",
        "SMTPConfig.example.php", "MailConfig.example.php", "FirebaseAuth.php", "FirebaseConfig.example.php", ".htaccess",
        "Actividad.php", "Comparacion.php", "Estaciones.php", "EstacionesConfig.example.php",
    ):
        yield WEB / "server" / name
    for name in ("business_logic/DomainError.php", "communication/HttpErrorMapper.php", "communication/MailTransport.php", "communication/OllamaClient.php", "communication/Geocoder.php", "communication/Meteo.php", "database/SqlGateway.php", "database/AuthRepository.php", "database/AeriqQueryCatalog.php", "database/AeriqRepository.php"):
        yield WEB / name
    # La configuración web de Firebase es pública (apiKey de navegador), no un secreto.
    # Se incluye si existe para que el paquete quede operativo; no se versiona en Git.
    firebase_config = WEB / "server" / "FirebaseConfig.php"
    if firebase_config.is_file():
        yield firebase_config
    yield WEB / "vendor" / ".htaccess"

# ----------------------------------------------------------------
#
# main() --> Text
#
# Coordina la ejecución del programa y devuelve su código de salida.
#
# ----------------------------------------------------------------
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", default=".dist/plesk/web")
    args = parser.parse_args()
    output = (ROOT / args.output).resolve()
    dist = (ROOT / ".dist").resolve()
    if output == dist or not output.is_relative_to(dist):
        parser.error("El destino debe ser una subcarpeta de .dist/.")
    if output.exists():
        parser.error("El destino ya existe. Usa --output con una carpeta nueva.")

    files = list(deploy_files())
    for source in files:
        if not source.is_file() or source.is_symlink():
            parser.error(f"Archivo ausente o enlace no admitido: {source.name}")
    for source in files:
        target = output / source.relative_to(WEB)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
    print(f"Paquete generado: {output}")
    print(f"Archivos: {len(files)}. Sin credenciales privadas ni vendor instalado.")
    print("Completa base de datos y correo según doc/despliegue.md.")

if __name__ == "__main__":
    main()
