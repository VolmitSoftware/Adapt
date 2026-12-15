"""Build the animation reference from Adapt's registration sites. Run from the repo root."""
import argparse
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
CLIENT = ROOT / 'adapters/client-common/src/main'
CUES = CLIENT / 'java/art/arcane/adapt/client/fx/cues'
CONTENT = ROOT / 'content/src/main/java/art/arcane/adapt/content'
DATA = CLIENT / 'resources/assets/adapt/adapt_fx/cues'
SKILLS = {skill: cls for cls, skill in re.findall(r'(\w+)Cues.register\(new CueSet\("(\w+)"\)',
          (CUES / 'SkillCues.java').read_text()) if skill != 'progress'}
SLOTS = ('FIRST', 'SECOND', 'THIRD')


def registrations():
    """CueSet names are local to a skill. Field looks can switch skill in the same file."""
    for path in sorted(CUES.glob('*.java')):
        code = path.read_text()
        owner = next((s for s in [*SKILLS, 'progress'] if path.stem.lower().startswith(s)), None)
        if path.stem == 'SpelunkerSonar':
            owner = 'excavation'
        pattern = r'(?:new CueSet\("(\w+)"\)|(\w+))\.(cue|timed|released)\("(\w+)"'
        for match in re.finditer(pattern, code):
            explicit, variable, mode, name = match.groups()
            skill = explicit or (variable if variable in SKILLS else owner)
            if not skill:
                raise ValueError((path, name))
            yield f'{skill}/{name}', path.stem, mode
        if owner == 'stealth':
            for match in re.finditer(r'\b(once|sound)\(cues,\s*"(\w+)"\s*,\s*', code):
                mode, name = match.groups()
                if mode == 'once' and re.match(r'(\w+)\s*->\s*\1\.sound\(', code[match.end():]):
                    mode = 'sound'
                yield f'{owner}/{name}', path.stem, mode
            for group in re.findall(r'\bquiet\(cues,([^)]+)\)', code):
                for name in re.findall(r'"(\w+)"', group):
                    yield f'{owner}/{name}', path.stem, 'quiet'
        for name in re.findall(r'Id.adapt\("(look/\w+)"\)', code):
            yield name, path.stem, 'shared'
        for name in re.findall(r'CueRuntime.register\(Id.adapt\((?:cues.skill\(\) \+ )?"([\w/]+)"', code):
            yield (owner + name if name.startswith('/') else name), path.stem, 'direct'
        if 'CueRuntime.register(FieldLooks.EDGE' in code:
            yield 'field/edge', path.stem, 'direct'


def pairs():
    for path in (CONTENT / 'mutation/pairs').glob('*/*Pairs.java'):
        code = path.read_text()
        yield from re.findall(r'PairAbility.register\(registrar, "(\w+)", "(\w+)",\s*AbilitySlot.(\w+),\s*(\w+)::new', code)
        for partner, names in re.findall(r'pair\(registrar, "(\w+)", ([^;]+)\);', code):
            for slot, name in zip(SLOTS, re.findall(r'(\w+)::new', names)):
                yield 'seaborne', partner, slot, name


# These actions never report a landed Outcome. Some tick independently, others deliberately
# return MISSED to avoid sound and cooldown on every pulse. Check the local visual instead.
QUIET = {
    'HeldBleed': 'RELEASE_CUE',
    'GhostBoard': 'CUE_GHOST_FILL',
    'BedrockStance': 'CUE_STONE_FLECKS',
    'GuardedStride': 'GuardFx.grant',
    'BarkedFooting': 'CUE_BARK_KICK',
    'FlowingAxe': 'LAYER_FLOW_PIPS',
    'SpadeHaft': 'Particles.dustTransition',
    'HushedMagnet': 'RiftMagnet.quietPull',
    'PocketHush': 'Particles.dustTransition',
    'IronSteed': 'LAYER_SADDLE',
    'RootedRunes': 'CUE_RUNE_STAGE',
    'AgedTomes': 'CUE_AGED_TICK',
    'LearnedBleeding': 'Particles.dustTransition',
    'WardShell': 'ring(Particles.dustTransition',
    'RainDilution': 'HudWidgets.EFFECT_RING',
    'BreathBank': 'SeaborneKit.flyTo',
    'DivingBell': 'FieldPort.current().attach',
    'DeepWaterCore': 'Particles.BUBBLE',
    'TideMeditation': 'TIDE_SPIRAL',
    'SkatingBloom': 'HerbalismParts.tick',
    'StonesetGolems': 'CUE_STONE_DRAW',
    'RunningFrames': 'vault(body)',
    'MagnetGatherers': 'item.setVelocity',
    'SwimmingGatherers': 'item.setVelocity',
    **dict.fromkeys(('BasaltArmor', 'GroundTruth', 'EarthenArmor', 'StoneBound'), 'Rgb moteTint()'),
}

# Golem upgrades modify actions performed by the original frames, runes and commands.
LENT = {'Forgemaster': 'super.lend', 'Runeforged': 'GolemMastery.registerTwins', 'GrandOverseer': 'getReach(upgradeLevel)'}


def executable(code):
    """Keep call sites, excluding comments, imports and text that merely describes the action."""
    return re.sub(r'(?s)/\*.*?\*/|//[^\n]*|(?m:^import .*?$)|"(?:\\.|[^"\\\n])*"', '', code)


# A double, a concealed player or a change to the hotbar can be the visible result.
# Check the implementation as well as the class name so a stale entry fails --check.
STEALTH_ROUTES = {
    'StealthSpeed': ('SneakSpeed.apply(', 'sneak speed and a private wool step'),
    'StealthSnatch': ('safeGiveItem(', 'inventory pickup and a private sound'),
    'StealthSmokePellet': ('smoke.release(', 'StealthSmoke / drifting smoke at impact'),
    'StealthUmbralRecovery': ('StealthVeil.apply(', 'food bar and extended invisibility'),
    'StealthShadowmeld': ('StealthVeil.veil(', 'concealment with smoke on entry and exit'),
    'StealthShadowDecoy': ('new DecoyActor(', 'moving double with the owner’s appearance'),
    'DeathMark': ('UnarmedFx.layer(', 'mark on the target and smoke on execution'),
    'UmbralForm': ('StealthVeil.veil(', 'concealment and a puff of smoke'),
    'PhantomDecoy': ('shadowDecoy.spawnDecoy(', 'double and smoke at departure'),
    'ShieldedDecoy': ('actor.block(', 'raised shield, reflected arrows and counter stacks'),
    'DecoyArcher': ('actor.use(', 'drawn bow and a fired arrow'),
    'RetracingDecoy': ('actor.replay(', 'double replays movement'),
    'MoundDecoy': ('registered.coat(', 'block coating and grit when it crumbles'),
    'SmokeBlind': ('glass.raise(', 'temporary tinted glass screen'),
}


def feedback(kind, path, code, classes, sources, quiet_pair):
    name = path.stem
    if name in STEALTH_ROUTES:
        site, result = STEALTH_ROUTES[name]
        if site not in code:
            raise ValueError(('Missing Stealth action', site, path))
        return f'{site[:-1]} / {result}'
    bind = re.search(r'ChronosBind\.([A-Z_]+)', code)
    if bind and name != 'ChronosTemporalEcho':
        return 'ChronosBind.' + bind[1] + ' / chronos/root'
    if name == 'Skyrunner':
        return 'wings / sky_fold and sky_beat, including predicted air jumps'
    if name == 'ArchitectGravityShift':
        return 'ModGravityPort / eased camera and body, ArchitectCues.warp'
    if name == 'ChronosStasisField':
        return 'StoppedTime.STASIS / suspended petals'
    if name == 'FrozenMoment':
        return 'StoppedTime.FROZEN / branching fractures and frozen_grip'
    if name == 'HerbalismHungryHippo':
        return 'vanilla eating and food bar / mealFx is for other abilities'
    if name == 'ChronosTemporalEcho':
        return 'RewindShadows.swing / held tool and delayed hit, projectile double, ChronosBind.ECHO'
    if name == 'ArchitectChalkLine':
        return 'surface chalk strokes / next open placement'
    if name in ('ChronosRewind', 'ChronosInstantRecall'):
        return 'RewindShadows.play / observer silhouettes'
    if kind == 'masterwork':
        return 'SkillFlourishes · four Masterwork strokes'
    if kind == 'mastery':
        return 'MasteryFlourishes · ' + name
    if name == 'EchoStrike':
        return 'RewindShadows.backhand / delayed sword strike'
    if kind == 'mutation':
        parent = re.search(r'class ' + name + r' extends (\w+)', code)[1]
        action = name
        while parent not in ('PairAbility', 'Signature'):
            base, = classes[parent]
            inherited = executable(sources[base])
            code += inherited
            action = parent
            parent = re.search(r'class ' + action + r'(?:<.*?>)? extends (\w+)', inherited)[1]
        if re.search(r'Outcome\.(?:INSTANT|lasting)|new Outcome\(', code):
            if re.search(r'(?<!\.)\bquote\(', code):
                if 'spendQuote(' not in code:
                    raise ValueError(('Unspent quote', path))
                if quiet_pair:
                    return action + '.spendQuote / local result only'
                return action + '.spendQuote → private hand gesture'
            if re.search(r'(?<!\.)\bfire\(', code):
                if quiet_pair:
                    return action + '.fire / local result only'
                return action + '.fire → private hand gesture on success'
        elif name in QUIET and QUIET[name] in code:
            return 'passive via ' + action + ' / ' + QUIET[name].replace('()', '').split('(')[0].removeprefix('Rgb ')
    if kind == 'upgrade':
        if re.search(r'(?<!\.)\bcue\([^;]*MutationCue\.', code):
            return 'SkillUpgrade.cue → private glint'
        if name in LENT and LENT[name] in code:
            return 'original golem action / ' + LENT[name]
    if kind == 'adaptation':
        # A visible result can also come from a world object, the HUD or a helper.
        site = re.search(r'\b(?:cue|[A-Z]\w*(?:Cues|Fx|Rigs?|Looks)\.(?!registered|fire|grant|hide|closeAll)\w+'
                         r'|FxPresets\.(?!failFizzle)\w+|FxTimeline\.\w+|PackScene\.\w+'
                         r'|shred\.apply|ArchitectMarks\.decal|KeenEyeScan\.glimmer|frames\.show|sendBlockState'
                         r'|wounds\.tick|LayerPort\.current\(\)\.show|ServantFrame\.register|NodeBehaviors\.register'
                         r'|GolemRunes\.register|glow\.show|PackRite\.open)\(|\.(?:particle|dust\w*|burst)\(', code)
        if site:
            return name + ' / ' + site[0].strip('.(')
    raise ValueError(('Check animation route', kind, path))


def hooks(code):
    """Direct evidence only. A shared helper or gameplay entity can supply additional feedback."""
    patterns = {
        'cue': r'\b\w*Cues?\.|\bcue\(|\bnew FxCue\(',
        'timeline': r'FxTimeline|RigTimeline|\.timeline\(',
        'display': r'\b(?:\w*Rig[s]?|PackScene|\w*Looks|\w*Surfaces|\w*Displays)\.',
        'particles': r'\.particle\(|\.dust\(|\.dustTransition\(|\.\w+\(Particles\.',
        'layer': r'LayerPort|LayerSpec|MarkViews\.|KineticsShred',
        'hud': r'HudStatus|HudWidgets|ScreenPort',
        'decoy': r'StealthSwap|DecoyActor|DecoySpec|\.spawnDecoy\(',
        'veil': r'StealthVeil\.|VeiledEquipment\.',
        'smoke': r'StealthSmoke\b|StealthFx\.smoke\w*\(|Particles\.(?:LARGE_)?SMOKE\b',
        'light': r'lightStates',
        'golem': r'GolemCoreBehaviors|GolemRunes|NodeBehaviors|ServantFrame',
        'motion': r'MotionGrant|MotionKernel|SneakSpeed\.apply|KineticsDive|GuardFx.grant|\.setVelocity\(',
        'field': r'FieldSpec|AnchorSpec',
        'preset': r'FxPresets\.',
        'emitter': r'\bfx\(|Fx\.now\(',
    }
    return ','.join(key for key, pattern in patterns.items() if re.search(pattern, code))


def inventory():
    sources = {p: p.read_text() for p in CONTENT.rglob('*.java')}
    classes = {}
    for path in sources:
        classes.setdefault(path.stem, []).append(path)
    coded = {cue: (file, mode) for cue, file, mode in registrations()}
    data = {}
    for path in DATA.rglob('*.json'):
        steps = json.loads(path.read_text())['steps']
        mode = 'data'
        if not steps:
            mode = 'quiet'
        elif all('sound' in step and 'shape' not in step for step in steps):
            mode = 'sound'
        data[str(path.relative_to(DATA).with_suffix(''))] = mode
    names = set(coded) | set(data)
    quiet_skills = set()
    rows = []
    used = set()
    gestures = ROOT / 'core/src/main/java/art/arcane/adapt/engine/mutation/IndirectGestures.java'
    strokes = {}
    for lead, partner, slot, points, ability in re.findall(
            r'draw\("(\w+)", "(\w+)", (\w+), ([-0-9, ]+)\)\)?[,;] // (\w+)', gestures.read_text()):
        key = lead, partner + '/' + slot.lower()
        path = tuple(map(int, points.split(', ')))
        if key in strokes or len(path) != 8:
            raise ValueError(('Invalid hand animation', key))
        strokes[key] = ability, path
    if not strokes:
        raise ValueError('No individual hand gestures found')
    designs = []

    def record(skill, kind, slot, path):
        used.add(path)
        code = sources[path]
        # Skill menus and ability IDs can share a name with a cue, even after the call is gone.
        literals = re.sub(r'\b(?:static\s+final\s+Id\s+ID\s*=|registerGroup\()[^;]*;', '', code)
        refs = set(re.findall(r'"(?:adapt:)?([\w/]+)"', literals))
        local = re.findall(r'HerbalismFidelity\.cue\([^;]*?"(\w+)"', literals)
        refs.update(f'{skill}/{cue}' for cue in local)
        stealth = re.findall(r'StealthDeclarations\.cue\("(\w+)"\)', literals)
        refs.update('stealth/' + cue for cue in stealth)
        refs = sorted(names.intersection(refs))
        code = executable(code)
        quiet_pair = kind == 'mutation' and (skill in quiet_skills or slot.split('/')[0] in quiet_skills)
        if kind == 'mutation' and (skill, slot) in strokes:
            ability, coordinates = strokes.pop((skill, slot))
            if ability != path.stem:
                raise ValueError(('Stale hand animation', skill, slot, ability, path.stem))
            first, x, y, bx, by, second, ex, ey = coordinates
            if not quiet_pair:
                designs.append((skill, slot, ability, f'{x}, {y}', str(first), f'{bx}, {by}', str(first + second), f'{ex}, {ey}'))
        rows.append((skill, kind, slot, path.stem, hooks(code) or 'indirect', ','.join(refs) or '-',
                     feedback(kind, path, code, classes, sources, quiet_pair)))

    for path, code in sources.items():
        if path.parent.name == 'skill' and path.stem.startswith('Skill') and 'registerAdaptation(' in code:
            skill = re.search(r'Id ID = Id.adapt\("(\w+)"', code)[1]
            if '.quietActivations()' in executable(code):
                quiet_skills.add(skill)
            record(skill, 'masterwork', 'ProgressMagic', path)
            for kind, name in re.findall(r'register(Adaptation|Mastery)\((\w+)\.ID', code):
                source, = classes[name]
                record(skill, kind.lower(), '-', source)
        if 'extends SkillUpgrade<' in code:
            skill = re.search(r'Id.adapt\("(\w+)/', code)[1]
            record(skill, 'upgrade', '-', path)

    slots = set()
    for lead, partner, slot, name in pairs():
        source, = [p for p in classes[name] if p.parent.name in (lead, 'signature')]
        if (lead, partner, slot) in slots:
            raise ValueError(('Duplicate slot', lead, partner, slot))
        slots.add((lead, partner, slot))
        record(lead, 'mutation', partner + '/' + slot.lower(), source)
    expected = {(a, b, slot) for a in SKILLS for b in SKILLS if a != b for slot in SLOTS}
    if slots != expected:
        raise ValueError(slots.symmetric_difference(expected))

    if strokes:
        raise ValueError(('Unknown gesture slots', list(strokes)))
    yield 'gestures', ('Skill', 'Partner and slot', 'Class', 'Start (cm)', 'Bend tick', 'Bend (cm)',
                       'End tick', 'End (cm)'), designs
    yield 'abilities', ('Skill', 'Kind', 'Partner and slot or ceremony', 'Class', 'Direct hooks', 'Matching cue literals', 'Feedback path'), rows
    yield 'cues', ('Cue', 'Client class', 'Registration', 'JSON'), [
        (name, *coded.get(name, ('-', data.get(name))), 'yes' if name in data else '-') for name in names]
    yield 'helpers', ('Content path', 'Direct hooks'), [
        (str(p.relative_to(CONTENT)), tags) for p, code in sources.items()
        if p not in used and (tags := hooks(executable(code)))]


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    for title, columns, records in inventory():
        target = ROOT / 'docs/animation' / (title + '.tsv')
        body = ''.join('\t'.join(row) + '\n' for row in [columns, *sorted(records)])
        if args.check:
            if target.read_text() != body:
                raise SystemExit(f'Stale animation reference in {target}')
        else:
            target.write_text(body)
        print(title, len(records))
