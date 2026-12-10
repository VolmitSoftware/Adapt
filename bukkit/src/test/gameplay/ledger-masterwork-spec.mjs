import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

// The masterwork spec as the code registers it: each skill's Masteries (registerMastery calls), their members and
// joint text, and the capstone text from the per-skill masterwork lang files.

const SKILL_DIR = 'content/src/main/java/art/arcane/adapt/content/skill'
const JAVA_ROOT = 'content/src/main/java'
const LANG_FILE = 'content/src/main/resources/adapt/lang/en_US.toml'
const MASTERWORK_LANG = 'content/src/main/resources/adapt/lang/masterwork'

export const SPEC_SOURCES = [SKILL_DIR, LANG_FILE, MASTERWORK_LANG]

function walk(dir, out = []) {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
        const full = path.join(dir, entry.name)
        if (entry.isDirectory()) walk(full, out)
        else if (entry.name.endsWith('.java')) out.push(full)
    }
    return out
}

/** Flat key/value sections of a TOML file; values are the quoted strings only. */
export function parseTomlStrings(text) {
    const sections = new Map()
    let current = ''
    for (const line of text.split('\n')) {
        const header = /^\s*\[([^\]]+)\]\s*$/.exec(line)
        if (header) {
            current = header[1].trim()
            continue
        }
        const field = /^\s*([A-Za-z0-9_]+)\s*=\s*"((?:[^"\\]|\\.)*)"/.exec(line)
        if (!field) continue
        const values = sections.get(current) ?? {}
        values[field[1]] = field[2].replace(/\\"/g, '"')
        sections.set(current, values)
    }
    return sections
}

export function kebab(key) {
    return key.replace(/_/g, '-')
}

/** registerMastery(Class.ID, Text.key("adapt.skill.<skill>.mastery.<key>"), Class.MEMBERS, ...) calls of one skill source. */
export function parseMasteryCalls(source) {
    const calls = []
    const pattern = /registerMastery\(\s*([A-Za-z0-9_]+)\.ID\s*,\s*Text\.key\("adapt\.skill\.([a-z_]+)\.mastery\.([a-z0-9_]+)"\)\s*,\s*([A-Za-z0-9_]+)\.MEMBERS/g
    for (const match of source.matchAll(pattern)) calls.push({ className: match[1], skill: match[2], key: match[3], membersOf: match[4] })
    const inherited = /registerInheritedMastery\(\s*([A-Za-z0-9_]+)\.([A-Z0-9_]+)\s*,\s*Text\.key\("adapt\.skill\.([a-z_]+)\.mastery\.([a-z0-9_]+)"\)\s*,\s*List\.of\(([^)]*)\)/g
    for (const match of source.matchAll(inherited)) {
        calls.push({ className: match[1], constant: match[2], skill: match[3], key: match[4],
            memberClasses: [...match[5].matchAll(/([A-Za-z0-9_]+)\.ID/g)].map(member => member[1]) })
    }
    return calls
}

/** The Id.adapt("...") value of a named static constant in a class source. */
export function parseIdConstant(source, constant) {
    return new RegExp(`\\b${constant}\\s*=\\s*Id\\.adapt\\("([^"]+)"\\)`).exec(source)?.[1] ?? null
}

/** The Id.adapt("...") of a class's static ID field and the classes its MEMBERS list names. */
export function parseMasteryClass(source) {
    const id = /\bID\s*=\s*Id\.adapt\("([^"]+)"\)/.exec(source)?.[1] ?? null
    const listed = /\bMEMBERS\s*=\s*List\.of\(([^)]*)\)/.exec(source)?.[1] ?? ''
    const members = [...listed.matchAll(/([A-Za-z0-9_]+)\.ID/g)].map(match => match[1])
    return { id, members }
}

export function buildSpec(project) {
    const files = walk(path.join(project, JAVA_ROOT))
    const byClass = new Map(files.map(file => [path.basename(file, '.java'), file]))
    const read = file => fs.readFileSync(file, 'utf8')
    const lang = parseTomlStrings(read(path.join(project, LANG_FILE)))
    const adaptationName = className => {
        const file = byClass.get(className)
        if (!file) return { id: null, name: className }
        const source = read(file)
        const id = /\bID\s*=\s*Id\.adapt\("([^"]+)"\)/.exec(source)?.[1] ?? null
        const section = /setLocalizationKey\("adapt\.([^"]+)"\)/.exec(source)?.[1] ?? (id ? id.replace('/', '.') : null)
        return { id: id ? `adapt:${id}` : null, name: (section && lang.get(section)?.name) || className }
    }
    const skills = new Map()
    for (const file of fs.readdirSync(path.join(project, SKILL_DIR)).filter(name => name.endsWith('.java')).sort()) {
        for (const call of parseMasteryCalls(read(path.join(project, SKILL_DIR, file)))) {
            const classFile = byClass.get(call.className)
            const parsed = !classFile ? { id: null, members: [] }
                : call.constant ? { id: parseIdConstant(read(classFile), call.constant), members: call.memberClasses }
                    : parseMasteryClass(read(classFile))
            const memberClasses = call.memberClasses ?? (call.membersOf === call.className ? parsed.members : parseMasteryClass(read(byClass.get(call.membersOf))).members)
            const members = memberClasses.map(adaptationName)
            const skill = skills.get(call.skill) ?? { id: call.skill, masteries: [] }
            skill.masteries.push({
                id: `${call.skill}.${kebab(call.key)}`,
                code_id: parsed.id,
                key: call.key,
                fuses: members.map(member => member.name),
                member_ids: members.map(member => member.id),
            })
            skills.set(call.skill, skill)
        }
    }
    const langDir = path.join(project, MASTERWORK_LANG)
    for (const name of fs.readdirSync(langDir).sort()) {
        const file = path.join(langDir, name, 'en_US.toml')
        if (!fs.existsSync(file)) continue
        const text = parseTomlStrings(read(file))
        const skillText = text.get(`skill.${name}`) ?? {}
        const names = text.get(`skill.${name}.mastery`) ?? {}
        const joints = text.get(`skill.${name}.mastery_perk`) ?? {}
        const skill = skills.get(name) ?? { id: name, masteries: [] }
        for (const mastery of skill.masteries) {
            mastery.name = names[mastery.key] ?? mastery.key
            mastery.joint = joints[mastery.key] ?? ''
        }
        skill.perk = skillText.masterwork_perk ?? ''
        if (skillText.masterwork_capstone) {
            const upgrade = skillText.masterwork_capstone
            skill.capstone = { id: `${name}.capstone`, name: /^([^:]+):/.exec(upgrade)?.[1]?.trim() ?? name, upgrade }
        }
        skills.set(name, skill)
    }
    return { source: 'code', skills: [...skills.values()].sort((a, b) => a.id.localeCompare(b.id)) }
}

export function defaultProject() {
    return path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../..')
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
    process.stdout.write(`${JSON.stringify(buildSpec(process.argv[2] ? path.resolve(process.argv[2]) : defaultProject()), null, 1)}\n`)
}
