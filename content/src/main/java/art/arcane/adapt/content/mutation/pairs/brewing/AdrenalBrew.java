package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewHold;
import art.arcane.adapt.content.adaptation.hunter.HunterInvis;
import art.arcane.adapt.content.adaptation.hunter.HunterJumpBoost;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeed;
import art.arcane.adapt.content.adaptation.hunter.HunterStrength;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Hunter, third ability: when a real attacker strikes you while Hunter's struck reflex is live, every
 * effect from a potion you brewed and drank rises one level for a short window, then returns to what it was with the
 * time it had left. Further hits refresh the window and never stack past one rise.
 */
public final class AdrenalBrew extends PairAbility<AdrenalBrew.Config> {
  private static final Id SURGE_HIT = Id.minecraft("entity.player.hurt_sweet_berry_bush");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  /** Ticks the raised effect outlasts the surge so the restore still finds it counted as the player's own brew. */
  private static final int GRACE_TICKS = 5;
  private static final List<Id> STRUCK = List.of(BloodFrenzy.ID, HunterStrength.ID, HunterSpeed.ID, HunterRegen.ID,
      HunterResistance.ID, HunterInvis.ID, HunterJumpBoost.ID, HunterLuck.ID);
  private static final Map<UUID, Map<Id, Surge>> SURGES = new ConcurrentHashMap<>();

  public AdrenalBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  static void forget(UUID player) {
    SURGES.remove(player);
  }

  static void clear() {
    SURGES.clear();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.causingEntity() instanceof LivingRef attacker)
        || attacker.uuid().equals(player.uuid()) || getActiveLevel(player) <= 0 || Brews.runningBrews(player).isEmpty()
        || !reflexLive(player)) {
      return;
    }
    fire(player, attacker, player.location(), Mutations.farmed(player, attacker), new Struck());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Map<Id, Surge> surges = SURGES.remove(e.player().uuid());
    if (surges != null) {
      for (Map.Entry<Id, Surge> entry : surges.entrySet()) {
        restore(e.player(), entry.getKey(), entry.getValue());
      }
    }
  }

  /** Holds Blood Frenzy or an original struck adaptation that hunger is not holding back. */
  private static boolean reflexLive(PlayerRef player) {
    if (!HunterStruck.holdsStruck(player)) {
      return false;
    }
    for (Id id : STRUCK) {
      Adaptation<?> held = PairAbility.owned(id, Adaptation.class);
      if (held != null && held.isEnabled() && held.getActiveLevel(player) > 0 && !HunterStruck.suppressed(held, player)) {
        return true;
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(Struck.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().tick();
    int window = (int) Math.max(1L, byLevel(getConfig().windowMillisByLevel, use.level()) / 50L);
    Map<Id, Surge> surges = SURGES.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    List<EffectInstance> raised = new ArrayList<>();
    for (EffectInstance effect : Brews.runningBrews(player)) {
      Surge surge = surges.get(effect.type());
      if (surge == null) {
        int cap = RESISTANCE.equals(effect.type()) ? getConfig().resistanceMaxAmplifier : getConfig().maxAmplifier;
        if (effect.amplifier() >= cap || effect.isInfinite()) {
          continue;
        }
        surge = new Surge(effect.amplifier(), effect.amplifier() + 1, now + effect.durationTicks(), now + window);
        surges.put(effect.type(), surge);
        Surge begun = surge;
        AdaptApi.scheduler().runEntity(player, () -> check(player, effect.type(), begun), window);
      } else {
        surge.until = now + window;
      }
      if (surge.originalEnd <= now || !BrewHold.retime(player, effect.type(), surge.raised, (int) Math.min(window + GRACE_TICKS, surge.originalEnd - now))) {
        surges.remove(effect.type());
        continue;
      }
      raised.add(effect);
    }
    if (raised.isEmpty()) {
      return Outcome.MISSED;
    }
    Rgb color = BrewFx.color(raised);
    cue(player.location(), new FxCue(BrewingDeclarations.Cues.ADRENAL_BREW, FxArgs.builder().color("color", color)
        .integer("count", raised.size()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .ring(BrewFx.swirl(color), 0.9D, 16, 1D).sound(SURGE_HIT, 0.5F, 0.6F));
    return Outcome.QUIET;
  }

  /** Ends a surge once its window has run out, or looks again later when a hit refreshed it. */
  private void check(PlayerRef player, Id type, Surge surge) {
    Map<Id, Surge> surges = SURGES.get(player.uuid());
    if (surges == null || surges.get(type) != surge) {
      return;
    }
    long left = surge.until - AdaptApi.clock().tick();
    if (left > 0L) {
      AdaptApi.scheduler().runEntity(player, () -> check(player, type, surge), left);
      return;
    }
    surges.remove(type, surge);
    restore(player, type, surge);
  }

  /** Puts the effect back at its own level with the time it had left, unless something else has replaced it since. */
  private static void restore(PlayerRef player, Id type, Surge surge) {
    EffectInstance running = player.effect(type);
    if (running == null || running.amplifier() != surge.raised) {
      return;
    }
    long remaining = surge.originalEnd - AdaptApi.clock().tick();
    if (remaining > 0L) {
      BrewHold.retime(player, type, surge.original, (int) remaining);
    } else {
      player.removeEffect(type);
    }
  }

  private static final class Surge {
    final int original;
    final int raised;
    final long originalEnd;
    long until;

    Surge(int original, int raised, long originalEnd, long until) {
      this.original = original;
      this.raised = raised;
      this.originalEnd = originalEnd;
      this.until = until;
    }
  }

  private record Struck() {
  }

  @ConfigDescription("When a real attacker strikes you with Hunter's struck reflex live, the potions you brewed and drank surge one level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the surge lasts after a hit at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the raised level up longer.")
    long[] windowMillisByLevel = {4_000L, 5_000L, 6_000L};
    @ConfigDoc(value = "Highest effect level a surge can reach, counted from 0 so 2 is level III.", impact = "Higher values let brews climb further.")
    int maxAmplifier = 2;
    @ConfigDoc(value = "Highest Resistance level a surge can reach, counted from 0 so 1 is level II.", impact = "Higher values let Resistance climb past 40 percent.")
    int resistanceMaxAmplifier = 1;
  }
}
