package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressurePoint;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Unarmed, second ability: Brickbat hits count as punches for Combo Chain and carry Pressure Point's
 * Slowness, so a stack of cobblestone becomes ranged knuckles.
 */
public final class BrickFists extends PairAbility<BrickFists.Config> {
  private final BrickbatHits hits = new BrickbatHits();
  private final Map<UUID, Integer> thrown = playerState();

  public BrickFists(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
    BrickbatHits.onModded(Id.adapt("architect/brick_fists"), this::seen);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pressureEveryByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null && !e.isCancelled()) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef victim)) {
      return Outcome.MISSED;
    }
    boolean acted = false;
    if (Combos.build(player, Integer.MAX_VALUE)) {
      acted = true;
    }
    UnarmedPressurePoint pressure = owned(UnarmedPressurePoint.ID, UnarmedPressurePoint.class);
    int count = thrown.getOrDefault(player.uuid(), 0) + 1;
    if (pressure != null && Parents.level(pressure, player) > 0 && count >= byLevel(getConfig().pressureEveryByLevel, use.level())) {
      count = 0;
      int amplifier = UnarmedPressure.stack(victim, UnarmedPressure.SLOWNESS, getConfig().maxSlownessAmplifier,
          getConfig().slownessTicks);
      UnarmedPressurePoint.strikeFx(this, player, victim, amplifier, false);
      acted = true;
    }
    thrown.put(player.uuid(), count);
    if (acted) {
      cue(victim.location().add(0D, victim.height() * 0.6D, 0D), FxCue.of(ArchitectDeclarations.Cues.COMBO_POP),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter unchanged) -> {
          });
    }
    return acted ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Brickbat hits build Combo Chain stacks and carry Pressure Point's Slowness.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Brickbat hits per Pressure Point Slowness at levels 1, 2 and 3.", impact = "Lower values slow targets more often.")
    int[] pressureEveryByLevel = {3, 2, 1};
    @ConfigDoc(value = "Highest Slowness amplifier brick hits stack to.", impact = "Higher values slow targets harder.")
    int maxSlownessAmplifier = 2;
    @ConfigDoc(value = "Ticks the Slowness lasts.", impact = "Higher values keep targets slow longer.")
    int slownessTicks = 60;
  }
}
