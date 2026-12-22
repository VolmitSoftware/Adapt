"""Signed-skin exports for the two studio accounts, written to a temporary ADAPT_DEMO_SKIN folder."""
import base64
import json
import os
from pathlib import Path
from unittest import mock

TEXTURES: dict[str, str] = {'Magic_Psycho': 'a1b2c3actor', 'Psycho_Magic': 'd4e5f6opponent'}


def url(name: str) -> str:
    return 'http://textures.minecraft.net/texture/' + TEXTURES[name]


def write(folder: Path, name: str, texture: str | None = None, named: str | None = None) -> Path:
    value: str = base64.b64encode(json.dumps({'profileName': name, 'textures': {'SKIN': {'url': 'http://textures.minecraft.net/texture/'
                                                                                         + (texture or TEXTURES[name])}}}).encode()).decode()
    path: Path = folder / (name + '.json')
    folder.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps({'name': named or name, 'id': '0', 'properties': [{'name': 'textures', 'value': value, 'signature': 's'}]}))
    return path


def install(case, folder: Path) -> Path:
    """Writes both skins into `folder` and points ADAPT_DEMO_SKIN at it for the test's lifetime."""
    for name in TEXTURES:
        write(folder, name)
    patcher = mock.patch.dict(os.environ, {'ADAPT_DEMO_SKIN': str(folder)})
    patcher.start()
    case.addCleanup(patcher.stop)
    return folder


def player(name: str, loaded: bool = True, texture: str | None = None, bob: bool = True) -> dict:
    return {'connected': True, 'name': name, 'skinLoaded': loaded, 'bobView': bob,
            'skinUrl': 'http://textures.minecraft.net/texture/' + (texture or TEXTURES[name]) if loaded else None}


def rows(*names: str) -> list[dict]:
    return [{'name': name, 'skinUrl': url(name)} for name in names]
