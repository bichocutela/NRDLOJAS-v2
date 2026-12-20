import hashlib
import io
import os
import re
import warnings
from pathlib import Path

import requests
from PIL import Image

PROJECT = "appcodigo-7f245"
ROOT = "https://raw.githubusercontent.com/bichocutela/NRDLOJAS-v2"
DOCUMENT = f"https://firestore.googleapis.com/v1/projects/{PROJECT}/databases/(default)/documents/config/appSettings"
LEGACY = "app/src/main/res/drawable-nodpi/hero_banner.png"
ASSET = r"\.github/data-jobs/banner-default/assets/[A-Za-z0-9_-]{1,80}\.(png|webp|jpg)"
MAX_BYTES = 5 * 1024 * 1024
MAX_PIXELS = 12_000_000


def asset_url(commit, path):
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise ValueError("Selecione um commit completo do repositório.")
    if path != LEGACY and not re.fullmatch(ASSET, path):
        raise ValueError("Selecione o banner padrão ou uma imagem na pasta de banners dedicada.")
    return f"{ROOT}/{commit}/{path}"


def verify_image(data, path):
    expected = {".png": "PNG", ".webp": "WEBP", ".jpg": "JPEG"}[Path(path).suffix]
    if not data or len(data) > MAX_BYTES:
        raise ValueError("Imagem vazia ou acima de 5 MiB.")
    Image.MAX_IMAGE_PIXELS = MAX_PIXELS
    try:
        with warnings.catch_warnings():
            warnings.simplefilter("error", Image.DecompressionBombWarning)
            with Image.open(io.BytesIO(data)) as img:
                if img.format != expected or img.width * img.height > MAX_PIXELS or getattr(img, "n_frames", 1) != 1:
                    raise ValueError("Formato, dimensões ou quantidade de quadros inválidos.")
                img.verify()
            with Image.open(io.BytesIO(data)) as img:
                img.load()
    except (OSError, Image.DecompressionBombWarning, Image.DecompressionBombError) as exc:
        raise ValueError("A imagem não pôde ser decodificada; nenhum banner foi publicado.") from exc
    return hashlib.sha256(data).hexdigest()


def download(http, url):
    with http.get(url, stream=True, allow_redirects=False, timeout=(10, 20)) as res:
        if res.status_code != 200:
            raise ValueError(f"Imagem indisponível no GitHub (HTTP {res.status_code}).")
        data = bytearray()
        for chunk in res.iter_content(65536):
            data.extend(chunk)
            if len(data) > MAX_BYTES:
                raise ValueError("Imagem acima de 5 MiB.")
        return bytes(data)


def response_json(res, step):
    if res.status_code != 200:
        raise ValueError(f"{step}: HTTP {res.status_code}.")
    return res.json()


def run(env, http):
    path = env["BANNER_PATH"]
    url = asset_url(env["BANNER_COMMIT"], path)
    mode = env["BANNER_MODE"]
    if mode not in {"validar", "publicar"}:
        raise ValueError("Modo inválido.")
    digest = verify_image(download(http, url), path)
    print(f"Imagem validada: {url}\nSHA-256: {digest}")
    if mode == "validar":
        print("Validação concluída, sem autenticação ou publicação.")
        return
    if env.get("BANNER_EXPECTED_SHA256", "").strip().lower() != digest:
        raise ValueError("Informe o SHA-256 exibido na validação da imagem antes de publicar.")
    email = env.get("FIREBASE_BANNER_EMAIL", "").strip()
    password = env.get("FIREBASE_BANNER_PASSWORD", "")
    api_key = env.get("FIREBASE_BANNER_API_KEY", "")
    if not email or not password or not api_key or email.lower() in {"mestre@nrdlojas.com", "admin@nrdlojas.com"}:
        raise ValueError("Configure a conta exclusiva de publicação, sem usar Mestre ou Admin.")
    auth = response_json(http.post(
        "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword",
        params={"key": api_key}, json={"email": email, "password": password, "returnSecureToken": True},
        allow_redirects=False, timeout=(10, 20)), "Login da conta de banner")
    token = auth.get("idToken")
    if not isinstance(token, str) or not token:
        raise ValueError("Login não retornou sessão válida.")
    headers = {"Authorization": "Bearer " + token}
    current = response_json(http.get(
        DOCUMENT, headers=headers, params={"mask.fieldPaths": "bannerUrl"},
        allow_redirects=False, timeout=(10, 20)), "Leitura do banner atual")
    if current.get("fields", {}).get("bannerUrl", {}).get("stringValue") == url:
        print("Este banner já está publicado; sem alterações.")
        return
    version = current.get("updateTime")
    if not isinstance(version, str) or not version:
        raise ValueError("Versão do documento indisponível; publicação cancelada.")
    response_json(http.patch(
        DOCUMENT, headers=headers, params={"updateMask.fieldPaths": "bannerUrl", "currentDocument.updateTime": version},
        json={"fields": {"bannerUrl": {"stringValue": url}}}, allow_redirects=False, timeout=(10, 20)),
        "Atualização exclusiva de bannerUrl")
    confirmed = response_json(http.get(
        DOCUMENT, headers=headers, params={"mask.fieldPaths": "bannerUrl"},
        allow_redirects=False, timeout=(10, 20)), "Conferência do banner publicado")
    if confirmed.get("fields", {}).get("bannerUrl", {}).get("stringValue") != url:
        raise ValueError("Não foi possível confirmar o banner publicado; confira o Painel Mestre antes de repetir.")
    print("Banner padrão publicado e conferido. Os campos da agenda não foram escritos.")


if __name__ == "__main__":
    try:
        run(os.environ, requests.Session())
    except requests.RequestException:
        raise SystemExit("Falha de rede; confira o Painel Mestre antes de repetir a publicação.") from None
    except (ValueError, KeyError, TypeError, AttributeError) as exc:
        # Exceptions from JSON decoding are handled as transport errors above.
        if not isinstance(exc, ValueError):
            raise SystemExit("Resposta ou configuração inesperada; confira o Painel Mestre.") from None
        raise SystemExit(str(exc)) from None
