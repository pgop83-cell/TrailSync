"""Sube a Hugging Face los .pmtiles generados y actualiza index.json (id -> bytes).

Uso: python subir_hf.py <repo_id> <carpeta_con_pmtiles>
Necesita la variable de entorno HF_TOKEN (llave con permiso de escritura).
"""
import json
import os
import sys

from huggingface_hub import HfApi, hf_hub_download

repo_id, carpeta = sys.argv[1], sys.argv[2]
api = HfApi(token=os.environ["HF_TOKEN"])
api.create_repo(repo_id, repo_type="dataset", private=False, exist_ok=True)

indice = {}
try:
    ruta = hf_hub_download(repo_id, "index.json", repo_type="dataset", token=os.environ["HF_TOKEN"])
    with open(ruta, encoding="utf-8") as f:
        indice = json.load(f) or {}
except Exception:
    pass

for nombre in sorted(os.listdir(carpeta)):
    if not nombre.endswith(".pmtiles"):
        continue
    ruta = os.path.join(carpeta, nombre)
    pais = nombre[: -len(".pmtiles")]
    print(f"Subiendo {nombre} ({os.path.getsize(ruta) / 1e6:.0f} MB)...", flush=True)
    api.upload_file(path_or_fileobj=ruta, path_in_repo=nombre, repo_id=repo_id,
                    repo_type="dataset", commit_message=f"Mapa {pais}")
    indice[pais] = os.path.getsize(ruta)

api.upload_file(path_or_fileobj=json.dumps(indice, indent=1).encode(), path_in_repo="index.json",
                repo_id=repo_id, repo_type="dataset", commit_message="Actualizar index.json")
print("index.json:", indice)
