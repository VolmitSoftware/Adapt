"""ui:check cases of group g3: the text prompts. On Paper the chest and pack clients answer them in a vanilla Dialog
(PaperDialogPrompts: one text input, Confirm and Cancel, Escape off); the native client types into the menu's own
fields (panel rows, or the edit box a skinned chest draws). Saved values are read back from the server folder
(plugins/Adapt/adapt.toml, plugins/Adapt/languages/de_DE.toml) or from the menu after it reopens, and every case puts
the files it changed back."""
from __future__ import annotations

import re
import time
from pathlib import Path
from typing import Callable

import proof_bridge as pb
from proof_cases import CaseContext, tree_summary
from proof_ui_checks import (Check, case, chat, close, console, give, learn, look, look_at, menu_slots, operator, ordinary, plain,
                             position, screen, shot, slot, summary, title, ui, use, wait_screen, wait_ui)

CONFIG: str = 'plugins/Adapt/adapt.toml'
LANGUAGE: str = 'plugins/Adapt/languages/de_DE.toml'
MESSAGE_KEY: str = 'adapt.config.gui.general_settings'
NEW_VALUE: str = 'Allgemein\\nTest'


# Shared ---------------------------------------------------------------------------------------------------------------

def surface_of(entry: dict) -> str:
    return str(entry.get('surface') or entry['id'].rsplit('-', 1)[1])


def server_file(ctx: CaseContext, relative: str) -> Path:
    log: Path | None = ctx.rcon.server_log
    if log is None:
        raise RuntimeError('no server folder known (rcon.server_log unset)')
    return log.parent.parent / relative


class Saved:
    """A server file as it was before the case; put() restores it (or removes it when it did not exist) and reloads."""

    def __init__(self, ctx: CaseContext, relative: str, reload: str) -> None:
        self.ctx: CaseContext = ctx
        self.path: Path = server_file(ctx, relative)
        self.reload: str = reload
        self.before: bytes | None = self.path.read_bytes() if self.path.is_file() else None

    def text(self) -> str:
        return self.path.read_text(encoding='utf-8', errors='replace') if self.path.is_file() else ''

    def put(self) -> None:
        if self.before is None:
            if self.path.is_file():
                self.path.unlink()
        elif not self.path.is_file() or self.path.read_bytes() != self.before:
            self.path.write_bytes(self.before)
        else:
            return
        time.sleep(0.3)
        if self.reload:
            console(self.ctx, self.reload)


def wait_file(saved: Saved, predicate: Callable[[str], bool], timeout: float = 6.0) -> str:
    deadline: float = time.monotonic() + timeout
    text: str = saved.text()
    while time.monotonic() < deadline:
        text = saved.text()
        if predicate(text):
            return text
        time.sleep(0.25)
    return text


def toml_value(text: str, key: str) -> str | None:
    match: re.Match[str] | None = re.search(r'(?m)^\s*"?' + re.escape(key) + r'"?\s*=\s*(.+?)\s*$', text)
    return match.group(1) if match else None


def toml_block(text: str, key: str) -> str:
    """The text of `key = [ ... ]`, multi-line arrays included."""
    match: re.Match[str] | None = re.search(r'(?ms)^\s*' + re.escape(key) + r'\s*=\s*\[.*?\]', text)
    return match.group(0) if match else ''


def bar(ctx: CaseContext) -> list[str]:
    return [plain(notice.get('text', '')) for notice in ctx.session.state().get('events', {}).get('actionbar', [])][-8:]


def clear_events(ctx: CaseContext) -> None:
    try:
        ctx.session.op('clear-events')
    except RuntimeError:
        pass


def key(ctx: CaseContext, name: str, times: int = 1) -> None:
    for _ in range(times):
        ctx.session.op('key', name=name, mods=[], action='tap')


def type_text(ctx: CaseContext, text: str, clear: int = 0) -> None:
    """Types into the focused field, first deleting up to `clear` characters from its end."""
    if clear:
        key(ctx, 'end')
        key(ctx, 'backspace', clear)
    ctx.session.op('type', text=text)
    time.sleep(0.3)


def log_tail(ctx: CaseContext, lines: int = 25) -> list[str]:
    log: Path | None = ctx.rcon.server_log
    if log is None or not log.is_file():
        return []
    text: list[str] = log.read_text(encoding='utf-8', errors='replace').splitlines()
    return [line[-240:] for line in text if re.search(r'(?i)config|adapt|exception|error', line)][-lines:]


def finish(ctx: CaseContext) -> None:
    """Answers a dialog left open with Cancel, then closes whatever screen is left. Escape on a config page reopens its
    parent, so Escape repeats until no screen comes back. close-screen is only the last resort: it closes the screen on
    the client alone, the server keeps the menu open, and the next open of a menu with the same title is then an
    in-place update the client never shows (BukkitMenuHost.open)."""
    found: dict = screen(ctx)
    if is_dialog(found):
        button: dict | None = dialog_button(found, 'Cancel')
        if button is not None:
            press_widget(ctx, button)
    for _ in range(4):
        close(ctx)
        time.sleep(0.6)
        if ctx.session.state().get('screen') is None:
            break
    if ctx.session.state().get('screen') is not None:
        try:
            ctx.session.op('close-screen')
        except RuntimeError:
            pass


# Vanilla dialogs ------------------------------------------------------------------------------------------------------

def is_dialog(found: dict | None) -> bool:
    if not found:
        return False
    names: str = str(found.get('class', '')) + ' ' + ' '.join(str(kind) for kind in found.get('kinds', []))
    return 'Dialog' in names


def named(found: dict | None, pattern: str) -> dict | None:
    """The first slot whose name matches: menu slots first, then the player rows a pack page may draw over."""
    if not found:
        return None
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    menu: list[dict] = menu_slots(found)
    rest: list[dict] = [entry for entry in found.get('slots', []) if entry not in menu]
    return next((entry for entry in menu + rest if entry.get('item') and expression.search(plain(entry.get('name')))), None)


def is_container(found: dict | None) -> bool:
    return bool(found) and 'slots' in found


def dialog_widgets(found: dict) -> list[dict]:
    return [widget for widget in found.get('widgets', []) if isinstance(widget, dict)]


def dialog_button(found: dict, label: str) -> dict | None:
    return next((widget for widget in dialog_widgets(found) if plain(widget.get('message')).strip() == label
                 and 'EditBox' not in str(widget.get('class', ''))), None)


def dialog_field(found: dict) -> dict | None:
    """The dialog's text input: an EditBox, or the scrollable body container that holds it (SimpleDialogScreen)."""
    widgets_: list[dict] = dialog_widgets(found)
    return (next((widget for widget in widgets_ if 'EditBox' in str(widget.get('class', ''))), None)
            or next((widget for widget in widgets_ if 'ScrollableLayout' in str(widget.get('class', '')) and widget.get('active')), None))


def press_widget(ctx: CaseContext, widget: dict) -> None:
    ctx.session.op('click', x=float(widget['x']) + float(widget.get('width', 0)) / 2,
                   y=float(widget['y']) + float(widget.get('height', 0)) / 2, button='left', mods=[], count=1)
    time.sleep(0.8)


def wait_dialog(ctx: CaseContext, timeout: float = 6.0) -> dict | None:
    return wait_screen(ctx, is_dialog, timeout)


def dialog_shape(found: dict | None) -> dict:
    if not found:
        return {}
    return {'class': found.get('class'), 'kinds': found.get('kinds'), 'title': title(found),
            'widgets': [{key_: widget.get(key_) for key_ in ('class', 'message', 'x', 'y', 'width', 'height', 'active')}
                        for widget in dialog_widgets(found)][:20]}


def answer(ctx: CaseContext, found: dict, text: str | None, clear: int = 0) -> None:
    """Types text into the dialog's input (when given) and presses Confirm; None presses Cancel."""
    if text is not None:
        field: dict | None = dialog_field(found)
        if field is not None:
            press_widget(ctx, field)
        type_text(ctx, text, clear)
        found = screen(ctx) or found
    button: dict | None = dialog_button(found, 'Confirm' if text is not None else 'Cancel')
    if button is None:
        raise RuntimeError('dialog has no ' + ('Confirm' if text is not None else 'Cancel') + ' button: ' + str(dialog_shape(found))[:600])
    press_widget(ctx, button)


def expect_dialog(check: Check, found: dict | None, wanted: str, label: str) -> bool:
    check.see(label, dialog_shape(found) if is_dialog(found) else (summary(found) if found else None))
    if not check.expect(is_dialog(found), f'{label}: no dialog opened (screen {None if not found else found.get("class")})'):
        return False
    check.expect(title(found) == wanted, f'{label}: dialog title {title(found)!r}, wanted {wanted!r}')
    check.expect(dialog_button(found, 'Confirm') is not None and dialog_button(found, 'Cancel') is not None,
                 f'{label}: dialog lacks Confirm/Cancel buttons')
    return True


def titled(text: str) -> Callable[[dict], bool]:
    return lambda found: is_container(found) and text in title(found)


def click_named(ctx: CaseContext, check: Check, found: dict | None, pattern: str, label: str, button: str = 'left') -> dict | None:
    """Clicks the menu slot named by pattern; None when the menu or slot is missing (recorded as a failure)."""
    if not check.expect(found is not None, f'{label}: no menu open'):
        return None
    entry: dict | None = named(found, pattern)
    if not check.expect(entry is not None, f'{label}: no slot named /{pattern}/ in {title(found)!r}'):
        check.see(label + '.menu', summary(found))
        return None
    check.see(label + '.slot', entry.get('index'))
    ctx.session.op('click', x=entry['x'], y=entry['y'], button=button, mods=[], count=1)
    time.sleep(0.9)
    return screen(ctx)


def pack_next(found: dict) -> dict | None:
    """PackPanelPage's foot Next: slot 87 when the page takes the player rows, else 51 (layout.json panel*)."""
    for index in (87, 51):
        entry: dict = slot(found, index)
        if entry and entry.get('item') and re.match(r'(?i)^next', plain(entry.get('name')).strip()):
            return entry
    return None


def find_on_leaves(ctx: CaseContext, found: dict, pattern: str, label: str) -> dict:
    """The menu showing a slot named by pattern, turning pack leaves (or menu pages) with their Next control."""
    for _ in range(6):
        if named(found, pattern) is not None:
            return found
        turn: dict | None = named(found, r'^(next|next page|›|»|→)$') or pack_next(found)
        if turn is None:
            return found
        ctx.session.op('click', x=turn['x'], y=turn['y'], button='left', mods=[], count=1)
        time.sleep(0.9)
        found = screen(ctx)
    return found


# Native panels --------------------------------------------------------------------------------------------------------

def panel(ctx: CaseContext, text: str, timeout: float = 8.0) -> dict | None:
    return wait_ui(ctx, lambda tree: tree.get('screen') == 'panel' and text in plain(tree.get('title')), timeout)


ITEM_PREFIXES: tuple[str, ...] = ('row:', 'entry:', 'action:')


def rows(tree: dict) -> list[dict]:
    """Panel items: list rows (row:N), themed tiles (entry:N) and header actions (action:N)."""
    return [widget for widget in pb.widgets(tree)
            if str(widget.get('id', '')).startswith(ITEM_PREFIXES) and str(widget.get('id', '')).count(':') == 1]


def row(tree: dict, pattern: str) -> dict | None:
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    return next((widget for widget in rows(tree) if expression.search(plain(widget.get('label')))), None)


def row_labels(tree: dict | None, pattern: str) -> list[str] | None:
    """Labels of the panel rows matching the pattern, or None when no panel was read."""
    if tree is None or tree.get('screen') != 'panel':
        return None
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    return [plain(widget.get('label')) for widget in rows(tree) if expression.search(plain(widget.get('label')))]


def slot_names(found: dict | None, pattern: str) -> list[str] | None:
    """Names of the menu slots matching the pattern, or None when no menu was read."""
    if not found:
        return None
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    return [plain(entry.get('name')) for entry in menu_slots(found) if entry.get('item') and expression.search(plain(entry.get('name')))]


def visible_names(found: dict | None, pattern: str, material: str | None = None) -> list[str] | None:
    """Reads the menu and the extra player rows occupied by a pack panel."""
    if not found:
        return None
    expression: re.Pattern[str] = re.compile(pattern, re.IGNORECASE)
    return [plain(item.get('name')) for item in found.get('slots', [])
            if item.get('item') and (material is None or item['item'] == material)
            and expression.search(plain(item.get('name')))]


def row_slot(widget: dict) -> int:
    return int(str(widget['id']).split(':', 1)[1])


def control(tree: dict, widget: dict) -> dict | None:
    """The row's own text field (setting:N) or the field of its stepper (setting:N.field)."""
    base: str = 'setting:' + str(row_slot(widget))
    return pb.find(tree, base + '.field') or pb.find(tree, base)


def press(ctx: CaseContext, widget: dict, button: int = 0) -> None:
    ctx.adapter.command('cursor', x=float(widget['x']) + float(widget['w']) / 2, y=float(widget['y']) + float(widget['h']) / 2)
    time.sleep(0.15)
    ctx.adapter.command('mouse', action='click', button=button)
    time.sleep(0.6)


def filter_rows(ctx: CaseContext, tree: dict, text: str) -> dict:
    """Types into the panel's own client-side search field when it shows, so long lists put the row on screen."""
    field: dict | None = pb.find(tree, 'search')
    if field is None or not field.get('w'):
        return tree
    press(ctx, field)
    type_text(ctx, text, 40)
    time.sleep(0.5)
    return ui(ctx)


def seek(ctx: CaseContext, tree: dict, pattern: str) -> tuple[dict, dict | None]:
    """The panel showing an item matching pattern: as shown, after the panel filter, or after turning leaves."""
    widget: dict | None = row(tree, pattern)
    if widget is not None:
        return tree, widget
    words: str = re.sub(r'[^A-Za-z _]', '', pattern).strip()
    if words and pb.find(tree, 'search') is not None:
        tree = filter_rows(ctx, tree, words)
        widget = row(tree, pattern)
        if widget is not None:
            return tree, widget
    for direction in ('leaf:next', 'leaf:previous'):
        for _ in range(16):
            turn: dict | None = pb.find(tree, direction)
            if turn is None or not turn.get('w') or turn.get('enabled') is False:
                break
            press(ctx, turn)
            tree = ui(ctx)
            widget = row(tree, pattern)
            if widget is not None:
                return tree, widget
    return tree, None


def open_row(ctx: CaseContext, check: Check, tree: dict | None, pattern: str, next_title: str, label: str) -> dict | None:
    if not check.expect(tree is not None, f'{label}: no panel open'):
        return None
    tree, widget = seek(ctx, tree, pattern)
    if not check.expect(widget is not None, f'{label}: no row /{pattern}/ in panel {plain(tree.get("title"))!r}'):
        check.see(label + '.panel', tree_summary(tree, 80))
        return None
    press(ctx, widget)
    return panel(ctx, next_title)


def editor_field(ctx: CaseContext, timeout: float = 3.0) -> dict | None:
    """The popover text editor a themed panel opens over a TEXT or NUMBER tile."""
    found: dict | None = wait_ui(ctx, lambda tree: pb.find(tree, 'editor.value.field') is not None
                                 or pb.find(tree, 'editor.value') is not None, timeout)
    return None if found is None else (pb.find(found, 'editor.value.field') or pb.find(found, 'editor.value'))


def type_into(ctx: CaseContext, check: Check, tree: dict, pattern: str, text: str, label: str, clear: int = 60) -> bool:
    """Types text in place into the item matching pattern: its own field, or the editor popover its click opens."""
    tree, widget = seek(ctx, tree, pattern)
    if not check.expect(widget is not None, f'{label}: no row /{pattern}/'):
        check.see(label + '.panel', tree_summary(tree, 80))
        return False
    field: dict | None = control(tree, widget)
    how: str = 'row field'
    if field is None:
        press(ctx, widget)
        field = editor_field(ctx)
        how = 'editor popover'
    if not check.expect(field is not None, f'{label}: row /{pattern}/ has no in-place field (click opened {screen_kind(ctx)})'):
        check.see(label + '.panel', tree_summary(ui(ctx), 80))
        return False
    check.see(label + '.field', {'how': how, **{key_: field.get(key_) for key_ in ('id', 'kind', 'label', 'state')}})
    press(ctx, field)
    type_text(ctx, text, clear)
    key(ctx, 'enter')
    time.sleep(1.0)
    return True


def dismissed(ctx: CaseContext, check: Check, tree: dict, pattern: str, text: str, label: str) -> bool:
    """Opens the item's editor popover, types text and leaves with Escape instead of Enter; True when it was typed."""
    tree, widget = seek(ctx, tree, pattern)
    field: dict | None = None
    if widget is not None:
        press(ctx, widget)
        field = editor_field(ctx)
    check.see(label + '.field', None if field is None else {key_: field.get(key_) for key_ in ('id', 'kind', 'state')})
    if field is None:
        return False
    press(ctx, field)
    type_text(ctx, text)
    key(ctx, 'escape')
    time.sleep(1.0)
    check.see(label + '.after', screen_kind(ctx))
    return True


def screen_kind(ctx: CaseContext) -> str:
    found: dict = screen(ctx)
    tree: dict = ui(ctx)
    return f'{found.get("class")} {title(found)[:60]!r} / {tree.get("screen")} {plain(tree.get("title"))!r}'


def no_dialog_since(check: Check, ctx: CaseContext, label: str) -> None:
    found: dict = screen(ctx)
    check.expect(not is_dialog(found), f'{label}: a dialog opened on the native client ({found.get("class")})')


# Config editor: value prompt ------------------------------------------------------------------------------------------

def open_general(ctx: CaseContext, check: Check) -> dict | None:
    operator(ctx)
    chat(ctx, '/adapt config edit')
    found: dict | None = wait_screen(ctx, titled('Configure Adapt'), 8.0)
    if found is None:
        check.see('root.retry', {'screen': screen_kind(ctx), 'state': {key_: ctx.session.state().get(key_) for key_ in ('screen', 'chatOpen', 'focused')},
                                 'log': log_tail(ctx, 6)})
        close(ctx)
        operator(ctx)
        check.see('root.console', console(ctx, 'execute as {actor} run adapt config edit')[0][:300])
        found = wait_screen(ctx, titled('Configure Adapt'), 8.0)
        check.see('root.consoleOpened', found is not None)
        if found is None:
            chat(ctx, '/adapt config edit')
            found = wait_screen(ctx, titled('Configure Adapt'), 8.0)
            check.see('root.log', log_tail(ctx, 6))
    check.see('root', summary(found) if found is not None else screen_kind(ctx))
    found = click_named(ctx, check, found, r'^Core$', 'root.core')
    found = wait_screen(ctx, titled('Configure: Core'), 6.0) if found is not None else None
    found = click_named(ctx, check, found, r'^General Settings$', 'core.general')
    return wait_screen(ctx, titled('Configure: General Settings'), 6.0) if found is not None else None


@case('config-value-prompt-chest', 'config-value-prompt-pack')
def config_value_prompt(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    close(ctx)
    saved: Saved = Saved(ctx, CONFIG, 'adapt config reload')
    picture: str = ''
    try:
        found: dict | None = open_general(ctx, check)
        if not check.expect(found is not None, 'General Settings page did not open'):
            return check.result()
        found = find_on_leaves(ctx, found, r'Experience Max Level', 'general')
        check.see('general', summary(found))
        if check.surface == 'chest':
            check.expect(int(named(found, r'Experience Max Level').get('index', -1) if named(found, r'Experience Max Level') else -1) == 28,
                         'Experience Max Level is not in slot 28 on the chest page')
        dialog: dict | None = click_named(ctx, check, found, r'Experience Max Level', 'field')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if not expect_dialog(check, dialog, 'Experience Max Level', 'prompt'):
            return check.result()
        picture = shot(ctx, 'config-value-dialog-' + check.surface)
        # Control: the same prompt answered with 1200 and Cancel instead of Confirm.
        field: dict | None = dialog_field(dialog)
        if field is not None:
            press_widget(ctx, field)
        type_text(ctx, '1200', 12)
        answer(ctx, screen(ctx) if is_dialog(screen(ctx)) else dialog, None)
        found = wait_screen(ctx, titled('Configure: General Settings'), 6.0)
        time.sleep(1.0)
        without: str | None = toml_value(saved.text(), 'experienceMaxLevel')
        check.see('control.toml', without)
        found = None if found is None else find_on_leaves(ctx, found, r'Experience Max Level', 'general')
        dialog = click_named(ctx, check, found, r'Experience Max Level', 'field2')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if not expect_dialog(check, dialog, 'Experience Max Level', 'prompt2'):
            return check.result()
        clear_events(ctx)
        answer(ctx, dialog, '1200', 12)
        back: dict | None = wait_screen(ctx, titled('Configure: General Settings'), 6.0)
        check.expect(back is not None, 'Confirm did not reopen Configure: General Settings')
        text: str = wait_file(saved, lambda raw: toml_value(raw, 'experienceMaxLevel') == '1200')
        check.see('afterConfirm.toml', toml_value(text, 'experienceMaxLevel'))
        check.expect(toml_value(text, 'experienceMaxLevel') == '1200', 'adapt.toml experienceMaxLevel is not 1200 after Confirm')
        check.see('afterConfirm.actionbar', bar(ctx))
        check.expect(any('Updated core.experienceMaxLevel' in line for line in bar(ctx)), 'no "Updated core.experienceMaxLevel" action bar')
        if back is None:
            return check.result(screenshot=picture)
        back = find_on_leaves(ctx, back, r'Experience Max Level', 'general')
        clear_events(ctx)
        dialog = click_named(ctx, check, back, r'Experience Max Level', 'invalid')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if expect_dialog(check, dialog, 'Experience Max Level', 'invalidPrompt'):
            answer(ctx, dialog, 'abc', 12)
            again: dict | None = wait_dialog(ctx, 6.0)
            check.see('invalid.actionbar', bar(ctx))
            check.expect(any('Invalid value' in line for line in bar(ctx)), 'no "Invalid value" action bar after abc')
            if expect_dialog(check, again, 'Experience Max Level', 'reasked'):
                answer(ctx, again, None)
                reopened: dict | None = wait_screen(ctx, titled('Configure: General Settings'), 6.0)
                check.expect(reopened is not None, 'Cancel did not reopen Configure: General Settings')
        check.expect(toml_value(saved.text(), 'experienceMaxLevel') == '1200', 'adapt.toml changed after abc/Cancel')
        check.control('Confirm (1200 typed, then Cancel)', toml_value(text, 'experienceMaxLevel'), without)
        return check.result(screenshot=picture)
    finally:
        finish(ctx)
        saved.put()
        ordinary(ctx)


@case('config-value-field')
def config_value_field(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    close(ctx)
    saved: Saved = Saved(ctx, CONFIG, 'adapt config reload')
    try:
        operator(ctx)
        chat(ctx, '/adapt config edit')
        tree: dict | None = panel(ctx, 'Configure Adapt')
        check.see('root', None if tree is None else tree_summary(tree, 40))
        tree = open_row(ctx, check, tree, r'^Core$', 'Configure: Core', 'core')
        tree = open_row(ctx, check, tree, r'^General Settings$', 'Configure: General Settings', 'general')
        if not check.expect(tree is not None, 'General Settings panel did not open'):
            return check.result()
        check.see('general.state', tree.get('state'))
        check.expect(str((tree.get('state') or {}).get('layout')) == 'FORM', 'General Settings is not a FORM panel')
        tree = filter_rows(ctx, tree, 'Experience')
        clear_events(ctx)
        # Control: the same field given abc (not a number, so nothing is sent) before 1300.
        without: str | None = None
        if type_into(ctx, check, tree, r'^Experience Max Level$', 'abc', 'control'):
            time.sleep(1.0)
            without = toml_value(saved.text(), 'experienceMaxLevel')
            check.see('control.toml', without)
            no_dialog_since(check, ctx, 'control')
        tree = filter_rows(ctx, ui(ctx), 'Experience')
        if type_into(ctx, check, tree, r'^Experience Max Level$', '1300', 'number'):
            text: str = wait_file(saved, lambda raw: toml_value(raw, 'experienceMaxLevel') == '1300')
            check.see('number.toml', toml_value(text, 'experienceMaxLevel'))
            check.expect(toml_value(text, 'experienceMaxLevel') == '1300', 'adapt.toml experienceMaxLevel is not 1300 after Enter')
            check.see('number.actionbar', bar(ctx))
            no_dialog_since(check, ctx, 'number')
            after: dict = ui(ctx)
            check.expect(after.get('screen') == 'panel', 'the panel closed after typing a value')
            check.control('a number (abc typed instead of 1300)', toml_value(text, 'experienceMaxLevel'), without)
        shown, text_row = seek(ctx, ui(ctx), r'Adapt Activator Block Name$')
        check.see('textRow', {key_: text_row.get(key_) for key_ in ('id', 'label', 'state')} if text_row else tree_summary(shown, 80))
        check.expect(text_row is not None and control(shown, text_row) is not None, 'Text row Adapt Activator Block Name has no field')
        return check.result(screenshot=shot(ctx, 'config-value-field-native'))
    finally:
        finish(ctx)
        saved.put()
        ordinary(ctx)


# Config editor: collections -------------------------------------------------------------------------------------------

def open_core_section(ctx: CaseContext, check: Check, section: str, page_title: str) -> dict | None:
    operator(ctx)
    chat(ctx, '/adapt config edit')
    found: dict | None = wait_screen(ctx, titled('Configure Adapt'), 8.0)
    found = click_named(ctx, check, found, r'^Core$', 'root.core')
    found = wait_screen(ctx, titled('Configure: Core'), 6.0) if found is not None else None
    found = click_named(ctx, check, found, '^' + section + '$', 'core.' + section)
    return wait_screen(ctx, titled(page_title), 6.0) if found is not None else None


def paged_list(ctx: CaseContext, check: Check, saved: Saved, chest: bool) -> None:
    """Puts 40 entries in blacklistedWorlds and pages through them; the caller restores the file."""
    paged: str = re.sub(r'(?ms)^(\s*blacklistedWorlds\s*=\s*)\[.*?\]',
                        lambda match: match.group(1) + '[' + ', '.join(f'"minecraft:qa_world_{index}"' for index in range(40)) + ']',
                        saved.text(), count=1)
    saved.path.write_text(paged, encoding='utf-8')
    check.see('paged.reload', console(ctx, 'adapt config reload'))
    # The config hotload watcher reloads again a few seconds after a file write and closes open config menus.
    time.sleep(7.0)
    found = open_general(ctx, check)
    found = None if found is None else find_on_leaves(ctx, found, r'Blacklisted Worlds', 'general')
    found = click_named(ctx, check, found, r'Blacklisted Worlds', 'paged')
    page = wait_screen(ctx, titled('Blacklisted Worlds'), 6.0) if found is not None else None
    if check.expect(page is not None, 'the 40-entry list did not open'):
        check.see('paged', summary(page))
        if chest:
            check.expect(plain(slot(page, 49).get('name')) == 'Page 1/2', f'slot 49 is {plain(slot(page, 49).get("name"))!r}, wanted Page 1/2')
            check.expect(plain(slot(page, 50).get('name')) == 'Next', 'no Next at slot 50 on the 40-entry list')
            check.expect(named(page, r'^#36$') is not None and named(page, r'^#37$') is None, 'page 1 does not end at #36')
        else:
            check.expect(named(page, r'^#37$') is None, 'pack page shows more than 36 rows at once')
        nxt: dict | None = named(page, r'^Next$') or named(page, r'^(›|»|→)$')
        if nxt is not None:
            ctx.session.op('click', x=nxt['x'], y=nxt['y'], button='left', mods=[], count=1)
            time.sleep(1.0)
            turned: dict = screen(ctx)
            check.see('paged.next', summary(turned))
            check.expect(named(turned, r'^#(37|40)$') is not None or named(turned, r'^#\d+$') != named(page, r'^#\d+$'),
                         'Next did not turn to the following entries')
    finish(ctx)
    saved.put()
    time.sleep(7.0)


@case('config-collection-editor-chest', 'config-collection-editor-pack')
def config_collection(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    chest: bool = check.surface == 'chest'
    close(ctx)
    saved: Saved = Saved(ctx, CONFIG, 'adapt config reload')
    picture: str = ''
    try:
        paged_list(ctx, check, saved, chest)
        found: dict | None = open_general(ctx, check)
        found = None if found is None else find_on_leaves(ctx, found, r'Blacklisted Worlds', 'general')
        found = click_named(ctx, check, found, r'Blacklisted Worlds', 'list')
        page: dict | None = wait_screen(ctx, titled('Blacklisted Worlds'), 6.0) if found is not None else None
        if not check.expect(page is not None, 'the Blacklisted Worlds page did not open'):
            return check.result()
        check.see('list', summary(page))
        check.see('list.title', title(page))
        if chest:
            check.expect(title(page) == 'Configure: Blacklisted Worlds', f'title {title(page)!r}')
            for index, text in ((4, 'Blacklisted Worlds'), (12, '#1'), (13, '#2'), (18, 'Back'), (19, 'Add entry')):
                check.expect(plain(slot(page, index).get('name')) == text, f'slot {index} is {plain(slot(page, index).get("name"))!r}, wanted {text!r}')
        else:
            for text in ('#1', '#2', 'Add entry'):
                check.expect(named(page, '^' + re.escape(text) + '$') is not None, f'pack page lacks {text!r}')
        picture = shot(ctx, 'config-collection-' + check.surface)
        # Control: the same Add entry prompt given minecraft:qa_world and answered with Cancel.
        dialog: dict | None = click_named(ctx, check, page, r'^Add entry$', 'controlAdd')
        dialog = wait_dialog(ctx) if dialog is not None else None
        without: bool | None = None
        if expect_dialog(check, dialog, 'Add entry', 'controlPrompt'):
            field: dict | None = dialog_field(dialog)
            if field is not None:
                press_widget(ctx, field)
            type_text(ctx, 'minecraft:qa_world')
            answer(ctx, screen(ctx) if is_dialog(screen(ctx)) else dialog, None)
            page = wait_screen(ctx, lambda shown: is_container(shown) and named(shown, r'^Add entry$') is not None, 6.0) or page
            time.sleep(1.0)
            without = 'minecraft:qa_world' in toml_block(saved.text(), 'blacklistedWorlds')
            check.see('control.listed', without)
        added: bool | None = None
        dialog = click_named(ctx, check, page, r'^Add entry$', 'add')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if expect_dialog(check, dialog, 'Add entry', 'addPrompt'):
            clear_events(ctx)
            answer(ctx, dialog, 'minecraft:qa_world')
            page = wait_screen(ctx, lambda shown: is_container(shown) and named(shown, r'^#3$') is not None, 6.0)
            check.expect(page is not None, 'the new entry #3 did not show after Confirm')
            text: str = wait_file(saved, lambda raw: 'minecraft:qa_world' in toml_block(raw, 'blacklistedWorlds'))
            added = 'minecraft:qa_world' in toml_block(text, 'blacklistedWorlds')
            check.expect(added, 'adapt.toml blacklistedWorlds lacks minecraft:qa_world')
            check.control('Confirm (minecraft:qa_world typed, then Cancel)', added, without)
            check.see('add.actionbar', bar(ctx))
            if page is not None:
                page = click_named(ctx, check, page, r'^#3$', 'remove', 'right')
                page = wait_screen(ctx, lambda shown: is_container(shown) and named(shown, r'^#2$') is not None
                                   and named(shown, r'^#3$') is None, 6.0)
                check.expect(page is not None, 'right click did not remove #3')
                text = wait_file(saved, lambda raw: 'minecraft:qa_world' not in raw)
                check.expect('minecraft:qa_world' not in text, 'adapt.toml still has minecraft:qa_world after the right click')
        if page is not None:
            dialog = click_named(ctx, check, page, r'^#1$', 'edit')
            dialog = wait_dialog(ctx) if dialog is not None else None
            if expect_dialog(check, dialog, '#1', 'editPrompt'):
                answer(ctx, dialog, None)
                page = wait_screen(ctx, lambda shown: is_container(shown) and named(shown, r'^#1$') is not None, 6.0)
                check.expect(page is not None, 'Cancel did not redraw the list page')
        if page is not None:
            key(ctx, 'escape')
            back: dict | None = wait_screen(ctx, titled('General Settings'), 6.0)
            check.see('escape.screen', screen_kind(ctx))
            check.see('escape.page', summary(screen(ctx)) if screen(ctx) else None)
            check.expect(back is not None, 'Escape did not return to General Settings')
        finish(ctx)
        found = open_core_section(ctx, check, 'Permission Xp Multipliers', 'Multipliers')
        found = None if found is None else find_on_leaves(ctx, found, r'^Multipliers$', 'permission')
        found = click_named(ctx, check, found, r'Multipliers$', 'map')
        page = wait_screen(ctx, titled('Configure: Multipliers'), 6.0) if found is not None else None
        if check.expect(page is not None, 'the Multipliers map page did not open'):
            check.see('map', summary(page))
            dialog = click_named(ctx, check, page, r'^Add entry$', 'mapAdd')
            dialog = wait_dialog(ctx) if dialog is not None else None
            if expect_dialog(check, dialog, 'New key', 'keyPrompt'):
                answer(ctx, dialog, 'adapt.xpmultiplier.vip')
                page = wait_screen(ctx, lambda shown: is_container(shown) and named(shown, r'^adapt\.xpmultiplier\.vip$') is not None, 6.0)
                check.expect(page is not None, 'the new map key did not show as a row')
                text = wait_file(saved, lambda raw: 'adapt.xpmultiplier.vip' in raw)
                check.see('map.toml', toml_value(text, 'adapt.xpmultiplier.vip'))
                check.expect(toml_value(text, 'adapt.xpmultiplier.vip') in ('0.0', '0'), 'adapt.toml lacks "adapt.xpmultiplier.vip" = 0.0')
        finish(ctx)
        return check.result(screenshot=picture)
    finally:
        finish(ctx)
        saved.put()
        ordinary(ctx)


@case('config-collection-editor-native')
def config_collection_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    close(ctx)
    saved: Saved = Saved(ctx, CONFIG, 'adapt config reload')
    picture: str = ''
    try:
        operator(ctx)
        chat(ctx, '/adapt config edit')
        tree: dict | None = panel(ctx, 'Configure Adapt')
        tree = open_row(ctx, check, tree, r'^Core$', 'Configure: Core', 'core')
        general: dict | None = open_row(ctx, check, tree, r'^General Settings$', 'Configure: General Settings', 'general')
        tree = open_row(ctx, check, general, r'^Blacklisted Worlds$', 'Configure: Blacklisted Worlds', 'list')
        if not check.expect(tree is not None, 'Blacklisted Worlds panel did not open'):
            return check.result()
        check.see('list', tree_summary(tree, 40))
        for text in ('#1', '#2'):
            found: dict | None = row(tree, '^' + re.escape(text) + '$')
            check.expect(found is not None and control(tree, found) is not None, f'row {text!r} has no in-place field')
        adder: dict | None = row(tree, r'^Add entry$')
        check.expect(adder is not None and (adder.get('state') or {}).get('hint', 'TEXT') == 'TEXT' or adder is not None and str(adder.get('id')).startswith('action:'),
                     'no Add entry control on the list panel')
        picture = shot(ctx, 'config-collection-native')
        # Control: the same Add entry editor given minecraft:qa_world and left with Escape instead of Enter.
        without: bool | None = None
        if dismissed(ctx, check, tree, r'^Add entry$', 'minecraft:qa_world', 'control'):
            without = 'minecraft:qa_world' in toml_block(saved.text(), 'blacklistedWorlds')
            check.see('control.listed', without)
        tree = ui(ctx)
        if tree.get('screen') != 'panel':
            chat(ctx, '/adapt config edit')
            tree = open_row(ctx, check, panel(ctx, 'Configure Adapt'), r'^Core$', 'Configure: Core', 'coreAgain')
            tree = open_row(ctx, check, tree, r'^General Settings$', 'Configure: General Settings', 'generalAgain')
            tree = open_row(ctx, check, tree, r'^Blacklisted Worlds$', 'Configure: Blacklisted Worlds', 'listAgain') or ui(ctx)
        if type_into(ctx, check, tree, r'^Add entry$', 'minecraft:qa_world', 'add', 0):
            tree = wait_ui(ctx, lambda shown: row(shown, r'^#3$') is not None, 6.0)
            check.expect(tree is not None, 'row #3 did not appear after Add entry')
            text: str = wait_file(saved, lambda raw: 'minecraft:qa_world' in raw)
            listed: bool = 'minecraft:qa_world' in toml_block(text, 'blacklistedWorlds')
            check.expect(listed, 'adapt.toml lacks minecraft:qa_world')
            check.control('Enter (minecraft:qa_world typed, then Escape)', listed, without)
        tree = ui(ctx)
        if type_into(ctx, check, tree, r'^#1$', 'minecraft:qa_edit', 'edit'):
            text = wait_file(saved, lambda raw: 'minecraft:qa_edit' in raw)
            check.expect('minecraft:qa_edit' in toml_block(text, 'blacklistedWorlds'), 'adapt.toml lacks the edited #1 value')
        tree = ui(ctx)
        third: dict | None = row(tree, r'^#3$')
        if check.expect(third is not None, 'no row #3 to remove'):
            press(ctx, third, 1)
            gone: dict | None = wait_ui(ctx, lambda shown: row(shown, r'^#3$') is None and row(shown, r'^#2$') is not None, 6.0)
            check.expect(gone is not None, 'right click did not remove row #3')
            check.expect('minecraft:qa_world"' not in wait_file(saved, lambda raw: 'minecraft:qa_world"' not in raw),
                         'adapt.toml still has minecraft:qa_world after the right click')
        no_dialog_since(check, ctx, 'list')
        finish(ctx)
        chat(ctx, '/adapt config edit')
        tree = panel(ctx, 'Configure Adapt')
        tree = open_row(ctx, check, tree, r'^Core$', 'Configure: Core', 'core2')
        tree = open_row(ctx, check, tree, r'^Effects$', 'Configure: Effects', 'effects')
        tree = open_row(ctx, check, tree, r'^Skill Particle Overrides$', 'Skill Particle Overrides', 'toggleMap')
        if check.expect(tree is not None, 'Skill Particle Overrides panel did not open'):
            check.see('toggleMap', tree_summary(tree, 30))
            entry_row: dict | None = row(tree, r'^skill-name$')
            switch: dict | None = None if entry_row is None else pb.find(tree, 'setting:' + str(row_slot(entry_row)))
            if check.expect(switch is not None, 'skill-name row has no switch'):
                check.see('switch', {key_: switch.get(key_) for key_ in ('id', 'kind', 'label', 'state')})
                press(ctx, switch)
                text = wait_file(saved, lambda raw: toml_value(raw, 'skill-name') == 'false')
                check.expect(toml_value(text, 'skill-name') == 'false', 'skill-name did not turn false in adapt.toml')
        finish(ctx)
        chat(ctx, '/adapt config edit')
        tree = panel(ctx, 'Configure Adapt')
        tree = open_row(ctx, check, tree, r'^Core$', 'Configure: Core', 'core3')
        tree = open_row(ctx, check, tree, r'^General Settings$', 'Configure: General Settings', 'general3')
        tree = open_row(ctx, check, tree, r'^Adaptation Usage Conflicts$', 'Adaptation Usage Conflicts', 'nested')
        if check.expect(tree is not None, 'Adaptation Usage Conflicts panel did not open'):
            entries: list[dict] = [widget for widget in rows(tree) if not re.search(r'Back|Add entry', plain(widget.get('label')))]
            check.see('nested', tree_summary(tree, 30))
            if not entries:
                check.see('nested.note', 'adaptationUsageConflicts has no entries in the default config; nothing to show read-only')
            check.expect(all(pb.find(tree, 'setting:' + str(row_slot(widget))) is None for widget in entries),
                         'a nested map value row has an editable field')
        return check.result(screenshot=picture)
    finally:
        finish(ctx)
        saved.put()
        ordinary(ctx)


# Language editor ------------------------------------------------------------------------------------------------------

@case('language-editor-prompts-chest', 'language-editor-prompts-pack')
def language_dialog(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    close(ctx)
    saved: Saved = Saved(ctx, LANGUAGE, '')
    picture: str = ''
    try:
        operator(ctx)
        chat(ctx, '/adapt language server edit de_DE')
        found: dict | None = wait_screen(ctx, titled('de_DE'), 10.0)
        check.see('categories', None if found is None else summary(found))
        if not check.expect(found is not None, 'the de_DE editor did not open'):
            return check.result()
        # GuiFrame footer: Back 45, Tools 46, page 49, Next 50; the body starts on row 1 (slot 9).
        if check.surface == 'chest':
            check.expect(plain(slot(found, 46).get('name')) == 'Search messages', 'slot 46 (footer tools) is not Search messages')
        else:
            found = find_on_leaves(ctx, found, r'^Search messages$', 'search')
        found = click_named(ctx, check, found, r'^Search messages$', 'search')
        prompt: dict | None = wait_dialog(ctx, 4.0)
        check.see('searchPrompt.screen', dialog_shape(prompt) if prompt else screen(ctx).get('class'))
        if expect_dialog(check, prompt, 'Search messages', 'searchPrompt'):
            answer(ctx, prompt, 'config.gui.general_settings')
        else:
            ctx.session.op('chat', text='config.gui.general_settings')
            time.sleep(1.0)
        results: dict | None = wait_screen(ctx, titled('Search'), 8.0)
        if not check.expect(results is not None, 'the search results did not open'):
            return check.result()
        check.see('results', summary(results))
        if check.surface == 'chest':
            check.expect(plain(slot(results, 9).get('name')) == MESSAGE_KEY, f'slot 9 (first body slot) is not {MESSAGE_KEY}')
        if not check.expect(named(results, '^' + re.escape(MESSAGE_KEY) + '$') is not None, f'search results lack {MESSAGE_KEY}'):
            return check.result()
        click_named(ctx, check, results, '^' + re.escape(MESSAGE_KEY) + '$', 'message')
        prompt = wait_dialog(ctx, 4.0)
        check.see('valuePrompt.screen', dialog_shape(prompt) if prompt else screen(ctx).get('class'))
        if expect_dialog(check, prompt, MESSAGE_KEY, 'valuePrompt'):
            picture = shot(ctx, 'language-dialog-' + check.surface)
            field: dict | None = dialog_field(prompt)
            if field is not None:
                press_widget(ctx, field)
            type_text(ctx, NEW_VALUE, 80)
            answer(ctx, screen(ctx) if is_dialog(screen(ctx)) else prompt, None)
            cancelled: str = saved.text()
            previous: str = (saved.before or b'').decode('utf-8', errors='replace')
            check.expect(cancelled == previous, 'Cancel wrote the proposed language value')
            results = wait_screen(ctx, titled('Search'), 6.0)
            check.see('afterCancel', summary(results or {}))
            if click_named(ctx, check, results, '^' + re.escape(MESSAGE_KEY) + '$', 'message after Cancel') is None:
                return check.result()
            prompt = wait_dialog(ctx)
            if not expect_dialog(check, prompt, MESSAGE_KEY, 'confirmed value prompt'):
                return check.result()
            answer(ctx, prompt, NEW_VALUE, 80)
        else:
            picture = shot(ctx, 'language-chat-prompt-' + check.surface)
            ctx.session.op('chat', text=NEW_VALUE)
            time.sleep(1.0)
        text: str = wait_file(saved, lambda raw: 'Allgemein\\nTest' in raw, 8.0)
        check.see('saved', [line for line in text.splitlines() if 'general_settings' in line][:3])
        check.expect('Allgemein\\nTest' in text, 'de_DE.toml does not hold the saved value')
        original: str = (saved.before or b'').decode('utf-8', errors='replace')
        check.control('the value prompt Confirm (the same de_DE.toml read before the case)',
                      [line for line in text.splitlines() if 'general_settings' in line][:3],
                      [line for line in original.splitlines() if 'general_settings' in line][:3], 'general_settings lines in de_DE.toml')
        reopened: dict | None = wait_screen(ctx, titled('de_DE'), 6.0)
        check.expect(reopened is not None, 'the editor did not reopen after saving')
        if reopened is not None and named(reopened, '^' + re.escape(MESSAGE_KEY) + '$') is not None:
            click_named(ctx, check, reopened, '^' + re.escape(MESSAGE_KEY) + '$', 'cancel')
            prompt = wait_dialog(ctx, 4.0)
            if prompt is not None:
                answer(ctx, prompt, None)
            else:
                ctx.session.op('chat', text='cancel')
                time.sleep(1.0)
            back: dict | None = wait_screen(ctx, titled('Search'), 6.0)
            check.expect(back is not None, 'cancel did not return to the same message list')
        return check.result(screenshot=picture)
    finally:
        finish(ctx)
        saved.put()
        ordinary(ctx)


@case('language-editor-prompts-native')
def language_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    close(ctx)
    saved: Saved = Saved(ctx, LANGUAGE, '')
    try:
        operator(ctx)
        chat(ctx, '/adapt language server edit de_DE')
        tree: dict | None = panel(ctx, 'de_DE', 10.0)
        if tree is None:
            check.see('open.retry', {'screen': screen_kind(ctx), 'log': log_tail(ctx, 6)})
            close(ctx)
            chat(ctx, '/adapt language server edit de_DE')
            tree = panel(ctx, 'de_DE', 10.0)
        if not check.expect(tree is not None, 'the native de_DE editor did not open'):
            return check.result(screen=screen(ctx).get('class'))
        check.see('categories', tree_summary(tree, 40))
        tree, search = seek(ctx, tree, r'^Search messages$')
        check.see('search.item', None if search is None else {key_: search.get(key_) for key_ in ('id', 'kind', 'label', 'state')})
        if check.expect(search is not None, 'search: the Search messages tile (slot 46, TEXT hint) is not on the native panel'):
            clear_events(ctx)
            # Control: the same search field given a key that matches nothing.
            without: list[str] | None = None
            if type_into(ctx, check, tree, r'^Search messages$', 'zz_qa_no_such_message', 'controlSearch', 40):
                empty: dict | None = panel(ctx, 'Search', 8.0)
                check.see('controlSearch.results', None if empty is None else tree_summary(empty, 30))
                hit: dict | None = None if empty is None else seek(ctx, empty, r'general[_ ]settings')[1]
                without = None if empty is None else ([] if hit is None else [plain(hit.get('label'))])
                finish(ctx)
                chat(ctx, '/adapt language server edit de_DE')
                tree = panel(ctx, 'de_DE', 10.0) or ui(ctx)
            if type_into(ctx, check, tree, r'^Search messages$', 'config.gui.general_settings', 'search', 40):
                results: dict | None = panel(ctx, 'Search', 8.0)
                check.expect(results is not None, 'typing a search did not show the results')
                no_dialog_since(check, ctx, 'search')
                if results is not None:
                    results, hit = seek(ctx, results, r'general[_ ]settings')
                    check.control('a matching search (zz_qa_no_such_message typed)', [] if hit is None else [plain(hit.get('label'))], without,
                                  'general_settings rows in the search results')
                    edit_message(ctx, check, saved, results)
                    return check.result(screenshot=shot(ctx, 'language-native'))
        finish(ctx)
        chat(ctx, '/adapt language server edit de_DE')
        tree = panel(ctx, 'de_DE', 10.0)
        group: dict | None = open_row(ctx, check, tree, r'^Config$', 'Config', 'category')
        if group is not None:
            edit_message(ctx, check, saved, group)
        return check.result(screenshot=shot(ctx, 'language-native'))
    finally:
        finish(ctx)
        saved.put()
        ordinary(ctx)


def edit_message(ctx: CaseContext, check: Check, saved: Saved, tree: dict) -> None:
    check.see('messages', tree_summary(tree, 30))
    clear_events(ctx)
    if type_into(ctx, check, tree, r'general[_ ]settings', NEW_VALUE, 'value', 80):
        text: str = wait_file(saved, lambda raw: 'Allgemein\\nTest' in raw, 8.0)
        check.see('saved', [line for line in text.splitlines() if 'general_settings' in line][:3])
        check.expect('Allgemein\\nTest' in text, 'de_DE.toml does not hold the typed value')
        # AdaptHud reaches the mod client over its own HUD channel, which the bridge's vanilla action bar log does not
        # record; the saved file above is the proof, the notices are kept as evidence only.
        check.see('notices', bar(ctx) + [plain((ui(ctx).get('state') or {}).get('message'))])
        no_dialog_since(check, ctx, 'value')


# Golemancy node Add Tag -----------------------------------------------------------------------------------------------

def golem_proof(ctx: CaseContext, *arguments: str) -> dict:
    ordinary(ctx)
    reply: dict | None = pb.proof(ctx.rcon, 'golem', ctx.actor, *arguments)
    if reply is None or reply.get('ok') is False:
        raise RuntimeError('proof golem ' + ' '.join(arguments) + ' refused: ' + str(reply)[:400])
    return reply


def start(ctx: CaseContext, *commands: str) -> None:
    close(ctx)
    ordinary(ctx)
    ctx.stage.set('arena')
    console(ctx, 'clear {actor}', 'adapt unmutate all player={actor}', 'gamemode survival {actor}', *commands)
    key(ctx, '1')
    look(ctx, 0.0, 0.0)


def open_node(ctx: CaseContext, check: Check) -> dict | None:
    start(ctx, 'adapt set skill golemancy 30 player={actor}')
    learn(ctx, 'adapt:golem/animus_binding', 1)
    learn(ctx, 'adapt:golem/node_weaving', 5)
    golem_proof(ctx, 'clear')
    x, y, z = position(ctx)
    try:
        placed: dict = golem_proof(ctx, 'node', 'collection', '2', '-1', '0')
    except RuntimeError as refused:
        check.see('node.firstTry', str(refused)[:300])
        time.sleep(1.5)
        golem_proof(ctx, 'clear')
        placed = golem_proof(ctx, 'node', 'collection', '2', '-1', '0')
    check.see('node', placed.get('node'))
    give(ctx, 'adapt:golemancy/crook')
    # RevealService shows the node hitboxes on a held-item change, so select another slot and come back to the crook.
    key(ctx, '2')
    time.sleep(0.3)
    key(ctx, '1')
    time.sleep(0.5)
    found: dict | None = None
    node: dict = placed.get('node') or {}
    nx, ny, nz = float(node.get('x', x + 2)), float(node.get('y', y - 1)), float(node.get('z', z))
    time.sleep(1.0)
    cell: str = f'{int(nx)} {int(ny) + 1} {int(nz)}'
    check.see('cell', {'button': console(ctx, f'execute if block {cell} minecraft:stone_button')[0][:120],
                       'air': console(ctx, f'execute if block {cell} minecraft:air')[0][:120],
                       'entities': console(ctx, f'execute positioned {nx + 0.5} {ny + 1} {nz + 0.5} if entity @e[distance=..1.5]')[0][:120]})
    for point in ((nx + 0.5, ny + 1.04, nz + 0.5), (nx + 0.5, ny + 1.1, nz + 0.5), (nx + 0.5, ny + 1.25, nz + 0.5)):
        check.see('target.' + format(point[1], '.2f'), look_at(ctx, point))
        use(ctx)
        found = wait_screen(ctx, node_menu, 4.0)
        if found is not None:
            break
        check.see('afterUse', screen_kind(ctx))
    return found


def node_menu(found: dict) -> bool:
    return bool(found) and ('Collection Node' in title(found) or str(found.get('class', '')).endswith('SkinScreen'))


@case('golem-node-tag-chest', 'golem-node-tag-pack')
def golem_tag_dialog(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    picture: str = ''
    try:
        found: dict | None = open_node(ctx, check)
        if not check.expect(found is not None, 'the Collection Node menu did not open'):
            return check.result()
        check.see('node.menu', summary(found))
        if check.surface == 'chest':
            check.expect(plain(slot(found, 21).get('name')) == 'Add Tag', 'slot 21 is not Add Tag')
        dialog: dict | None = click_named(ctx, check, found, r'^Add Tag$', 'addTag')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if not expect_dialog(check, dialog, 'Item tag, such as #logs', 'tagPrompt'):
            return check.result()
        picture = shot(ctx, 'golem-tag-dialog-' + check.surface)
        # Control: the same Add Tag prompt given #logs and answered with Cancel.
        field: dict | None = dialog_field(dialog)
        if field is not None:
            press_widget(ctx, field)
        type_text(ctx, '#logs')
        answer(ctx, screen(ctx) if is_dialog(screen(ctx)) else dialog, None)
        found = wait_screen(ctx, titled('Collection Node'), 6.0)
        without: list[str] | None = visible_names(found, r'^#minecraft:logs$')
        check.see('control.tags', without)
        check.expect(without == [], 'cancelled tag appeared in the node filter')
        dialog = click_named(ctx, check, found, r'^Add Tag$', 'addTag2')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if not expect_dialog(check, dialog, 'Item tag, such as #logs', 'tagPrompt2'):
            return check.result()
        clear_events(ctx)
        answer(ctx, dialog, '#logs')
        menu: dict | None = wait_screen(ctx, lambda shown: titled('Collection Node')(shown) and named(shown, r'^#minecraft:logs$') is not None, 6.0)
        check.expect(menu is not None, 'the node menu did not reopen with #minecraft:logs')
        if check.surface == 'chest' and menu is not None:
            check.expect(plain(slot(menu, 27).get('name')) == '#minecraft:logs', 'slot 27 did not hold the saved tag')
        check.control('Confirm (#logs typed, then Cancel)', visible_names(menu, r'^#minecraft:logs$'), without, 'saved node filter tags')
        check.see('added.actionbar', bar(ctx))
        check.expect(any('#minecraft:logs added to the filter' in line for line in bar(ctx)), 'no "added to the filter" action bar')
        menu = menu or wait_screen(ctx, titled('Collection Node'), 3.0)
        dialog = click_named(ctx, check, menu, r'^Add Tag$', 'badTag')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if expect_dialog(check, dialog, 'Item tag, such as #logs', 'badPrompt'):
            answer(ctx, dialog, '#not_a_tag')
            again: dict | None = wait_dialog(ctx, 6.0)
            if expect_dialog(check, again, 'Item tag, such as #logs', 'reasked'):
                answer(ctx, again, None)
                back: dict | None = wait_screen(ctx, titled('Collection Node'), 6.0)
                check.expect(back is not None, 'Cancel did not reopen the node menu')
                if back is not None:
                    kept: bool = plain(slot(back, 27).get('name')) == '#minecraft:logs' and named(back, r'not_a_tag') is None
                    check.expect(kept, 'the filter changed after the unknown tag and Cancel')
        return check.result(screenshot=picture)
    finally:
        finish(ctx)
        try:
            golem_proof(ctx, 'clear')
        except RuntimeError:
            pass


@case('golem-node-tag-native')
def golem_tag_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    try:
        found: dict | None = open_node(ctx, check)
        if not check.expect(found is not None, 'the Collection Node menu did not open'):
            return check.result()
        check.see('node.menu', summary(found))
        check.see('node.widgets', dialog_shape(found).get('widgets'))
        check.expect(str(found.get('class', '')).endswith('SkinScreen'), f'node menu is {found.get("class")}, wanted the mod SkinScreen')
        check.expect(any('EditBox' in str(widget.get('class', '')) for widget in dialog_widgets(found)), 'no edit box on the node skin')
        field: dict | None = next((widget for widget in dialog_widgets(found) if 'EditBox' in str(widget.get('class', ''))), None)
        target: dict = field if field is not None else {'x': slot(found, 21)['x'] - 8, 'y': slot(found, 21)['y'] - 8, 'width': 16, 'height': 16}
        # Control: the same field given #not_a_tag (no such item tag) and Enter.
        press_widget(ctx, target)
        type_text(ctx, '#not_a_tag', 20)
        key(ctx, 'enter')
        time.sleep(1.5)
        shown: dict = screen(ctx)
        check.see('control.menu', summary(shown) if shown else None)
        without: str | None = plain(slot(shown, 27).get('name')) or None if node_menu(shown) else None
        check.expect(node_menu(shown), 'the node skin closed after #not_a_tag + Enter')
        if node_menu(shown):
            target = next((widget for widget in dialog_widgets(shown) if 'EditBox' in str(widget.get('class', ''))), target)
        press_widget(ctx, target)
        clear_events(ctx)
        type_text(ctx, '#logs', 20)
        key(ctx, 'enter')
        menu: dict | None = wait_screen(ctx, lambda shown: node_menu(shown) and plain(slot(shown, 27).get('name')) == '#minecraft:logs', 6.0)
        check.expect(menu is not None, 'typing #logs + Enter did not put #minecraft:logs in slot 27')
        check.control('a real tag (#not_a_tag typed instead of #logs)', None if menu is None else plain(slot(menu, 27).get('name')), without)
        check.see('after', summary(screen(ctx)))
        # Notices reach the mod client through its HUD channel, not the vanilla action bar the bridge logs.
        check.see('actionbar', bar(ctx))
        check.expect(not is_dialog(screen(ctx)), 'a dialog opened on the native client')
        return check.result(screenshot=shot(ctx, 'golem-tag-native'))
    finally:
        finish(ctx)
        try:
            golem_proof(ctx, 'clear')
        except RuntimeError:
            pass


# Explorer's Atlas New waypoint ----------------------------------------------------------------------------------------

def open_atlas(ctx: CaseContext, check: Check) -> None:
    start(ctx)
    ctx.rcon.command(f'adapt set skill discovery 100 player={ctx.actor}')
    ctx.rcon.command(f'adapt set skill agility 100 player={ctx.actor}')
    ctx.rcon.command(f'adaptqa demo mutate {ctx.actor} discovery agility')
    learn(ctx, 'adapt:discovery/upgrade/omniscience', 1)
    check.see('given', give(ctx, 'adapt:discovery/tool/explorers_atlas').get('slots'))
    key(ctx, '1')
    look(ctx, 0.0, -60.0)
    use(ctx)


@case('atlas-new-waypoint-chest', 'atlas-new-waypoint-pack')
def atlas_dialog(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, surface_of(entry))
    picture: str = ''
    waypoint_material: str | None = 'minecraft:lodestone' if check.surface == 'pack' else None
    try:
        open_atlas(ctx, check)
        found: dict | None = wait_screen(ctx, titled("Explorer's Atlas"), 6.0)
        if not check.expect(found is not None, "the Explorer's Atlas did not open"):
            return check.result()
        check.see('atlas', summary(found))
        if check.surface == 'chest':
            check.expect(plain(slot(found, 8).get('name')) == 'New waypoint', 'slot 8 is not New waypoint')
        dialog: dict | None = click_named(ctx, check, found, r'^New waypoint$', 'new')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if not expect_dialog(check, dialog, 'Waypoint name', 'namePrompt'):
            return check.result()
        picture = shot(ctx, 'atlas-dialog-' + check.surface)
        # Control: the same New waypoint prompt given QA Camp and answered with Cancel.
        field: dict | None = dialog_field(dialog)
        if field is not None:
            press_widget(ctx, field)
        type_text(ctx, 'QA Camp')
        answer(ctx, screen(ctx) if is_dialog(screen(ctx)) else dialog, None)
        found = wait_screen(ctx, titled("Explorer's Atlas"), 6.0)
        without: list[str] | None = visible_names(found, r'QA Camp$', waypoint_material)
        check.see('control.camp', without)
        dialog = click_named(ctx, check, found, r'^New waypoint$', 'new2')
        dialog = wait_dialog(ctx) if dialog is not None else None
        if not expect_dialog(check, dialog, 'Waypoint name', 'namePrompt2'):
            return check.result()
        answer(ctx, dialog, 'QA Camp')
        atlas: dict | None = wait_screen(ctx, lambda shown: titled("Explorer's Atlas")(shown) and named(shown, r'QA Camp$') is not None, 6.0)
        check.control('Confirm (QA Camp typed, then Cancel)', visible_names(atlas, r'QA Camp$', waypoint_material), without, 'QA Camp waypoints on the Atlas page')
        if check.expect(atlas is not None, 'the Atlas did not reopen showing the QA Camp waypoint'):
            check.see('afterConfirm', summary(atlas))
            dialog = click_named(ctx, check, atlas, r'^New waypoint$', 'cancel')
            dialog = wait_dialog(ctx) if dialog is not None else None
            if expect_dialog(check, dialog, 'Waypoint name', 'cancelPrompt'):
                answer(ctx, dialog, None)
                again: dict | None = wait_screen(ctx, titled("Explorer's Atlas"), 6.0)
                if check.expect(again is not None, 'Cancel did not reopen the Atlas'):
                    camps: list[str] = visible_names(again, r'QA Camp$', waypoint_material) or []
                    check.expect(len(camps) == 1, f'{len(camps)} QA Camp waypoints after Cancel, wanted 1')
        return check.result(screenshot=picture)
    finally:
        finish(ctx)
        console(ctx, 'adapt unmutate all player={actor}')


@case('atlas-new-waypoint-native')
def atlas_native(ctx: CaseContext, entry: dict) -> dict:
    check: Check = Check(ctx, 'native')
    try:
        open_atlas(ctx, check)
        tree: dict | None = panel(ctx, "Explorer's Atlas", 8.0)
        if not check.expect(tree is not None, "the native Explorer's Atlas did not open"):
            return check.result(screen=screen(ctx).get('class'))
        check.see('atlas', tree_summary(tree, 30))
        # Control: the same New waypoint editor given QA Camp and left with Escape instead of Enter.
        without: list[str] | None = None
        if dismissed(ctx, check, tree, r'^New waypoint$', 'QA Camp', 'control'):
            shown: dict = ui(ctx)
            check.see('control.panel', tree_summary(shown, 30))
            without = row_labels(shown, r'QA Camp$')
            if shown.get('screen') != 'panel':
                open_atlas(ctx, check)
            tree = panel(ctx, "Explorer's Atlas", 8.0) or ui(ctx)
        if type_into(ctx, check, tree, r'^New waypoint$', 'QA Camp', 'new', 0):
            after: dict | None = wait_ui(ctx, lambda shown: row(shown, r'QA Camp$') is not None, 6.0)
            check.expect(after is not None, 'no QA Camp row after typing the name')
            check.see('after', None if after is None else tree_summary(after, 30))
            check.control('Enter (QA Camp typed, then Escape)', row_labels(after, r'QA Camp$'), without, 'QA Camp rows on the Atlas panel')
            no_dialog_since(check, ctx, 'new')
        return check.result(screenshot=shot(ctx, 'atlas-native'))
    finally:
        finish(ctx)
        console(ctx, 'adapt unmutate all player={actor}')
