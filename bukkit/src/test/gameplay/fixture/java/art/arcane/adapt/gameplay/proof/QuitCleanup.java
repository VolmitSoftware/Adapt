package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Runs what abilities do when their player leaves, so an effect that outlives its ability ends without a relog. */
final class QuitCleanup {
    private QuitCleanup() {
    }

    static List<Object> abilities(SkillRegistry registry) {
        List<Object> abilities = new ArrayList<>();
        for (Skill<?> skill : registry.getAllSkills()) {
            abilities.addAll(skill.getAdaptations());
        }
        for (MutatedSkill mutated : registry.getBuiltMutatedSkills()) {
            abilities.addAll(mutated.getSignatures());
            for (Adaptation<?> switched : mutated.switchedAdaptations()) {
                if (!abilities.contains(switched)) {
                    abilities.add(switched);
                }
            }
        }
        return abilities;
    }

    /** The failures, one line each. */
    static List<String> run(PlayerRef player, Collection<?> abilities) {
        List<String> failures = new ArrayList<>();
        for (Object ability : abilities) {
            for (Method method : ability.getClass().getMethods()) {
                if (method.getAnnotation(Handle.class) == null || method.getParameterCount() != 1
                        || method.getParameterTypes()[0] != PlayerQuitEvent.class) {
                    continue;
                }
                try {
                    method.setAccessible(true);
                    method.invoke(ability, new PlayerQuitEvent(player));
                } catch (InvocationTargetException failure) {
                    failures.add(ability.getClass().getSimpleName() + ": " + failure.getCause().getMessage());
                } catch (IllegalAccessException failure) {
                    throw new IllegalStateException(failure);
                }
            }
        }
        return failures;
    }
}
