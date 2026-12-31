package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne leading Hunter, second ability: monsters your Ink Veil blinds lose track of you completely for a while. */
public final class InkEscape extends PairAbility<InkEscape.Config> {
  private final Map<UUID, Lost> lost = new ConcurrentHashMap<>();

  public InkEscape(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
    requires(SeaborneInkVeil.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      InkWatch.watch(e, (PlayerRef owner, List<LivingRef> blinded) -> fire(owner, null, owner.location(), false, blinded));
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityTargetEvent e) {
    Lost mark = lost.get(e.entity().uuid());
    if (mark == null || e.target() == null) {
      return;
    }
    if (System.currentTimeMillis() > mark.until()) {
      lost.remove(e.entity().uuid());
    } else if (e.target().uuid().equals(mark.player())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    List<?> blinded = context(List.class);
    if (blinded == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long until = System.currentTimeMillis() + byLevel(getConfig().ticksByLevel, use.level()) * 50L;
    lost.values().removeIf((Lost mark) -> System.currentTimeMillis() > mark.until());
    for (Object entry : blinded) {
      if (entry instanceof LivingRef monster && lost.size() < getConfig().maxTracked) {
        lost.put(monster.uuid(), new Lost(player.uuid(), until));
        if (monster instanceof MobRef mob) {
          boolean search = FieldPort.current().available();
          AdaptApi.scheduler().runEntity(mob, () -> {
            if (mob.target() != null && mob.target().uuid().equals(player.uuid())) {
              LoseTarget.dropOwned(mob);
            }
            if (search && !mob.goals().has(InkSearchGoal.KEY)) {
              mob.goals().add(1, new InkSearchGoal(mob, until));
              AdaptApi.scheduler().runEntity(mob, () -> mob.goals().removeAll(InkSearchGoal.KEY),
                  Math.max(1L, (until - System.currentTimeMillis()) / 50L) + 2L);
            }
          });
        }
      }
    }
    return Outcome.INSTANT;
  }

  private record Lost(UUID player, long until) {
  }

  @ConfigDescription("Monsters your Ink Veil blinds lose track of you completely for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the blinded monsters cannot target you at levels 1, 2 and 3.", impact = "Higher values give you longer to escape.")
    int[] ticksByLevel = {60, 100, 140};
    @ConfigDoc(value = "Most monsters kept off you at once.", impact = "Higher values cover bigger crowds.")
    int maxTracked = 256;
  }
}
