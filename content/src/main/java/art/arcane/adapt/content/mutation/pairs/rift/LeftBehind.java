package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/**
 * Rift leading Brewing, third ability: a Phase Step blink or a pearl landing strips every harmful effect off you and
 * lays it, at its level and a share of its remaining time, on the hostile creatures where you stood.
 */
public final class LeftBehind extends PairAbility<LeftBehind.Config> {
  private static final Id CUE = Id.adapt("rift/left_behind");
  private static final Id ICON = Id.minecraft("spider_eye");

  public LeftBehind(MutationSlot slot) {
    super(slot, Config.class, ICON);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().targetsByLevel, level), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !(RiftMoves.isPhase(e) || RiftMoves.isPearl(e))) {
      return;
    }
    fire(player, null, RiftMoves.from(e), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerTeleportEvent teleport = context(PlayerTeleportEvent.class);
    if (teleport == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> shed = new ArrayList<>();
    for (String name : getConfig().harmfulEffects) {
      EffectInstance effect = player.effect(Id.parse(name));
      if (effect != null) {
        shed.add(effect);
      }
    }
    if (shed.isEmpty()) {
      return Outcome.MISSED;
    }
    for (EffectInstance effect : shed) {
      player.removeEffect(effect.type());
    }
    Loc from = RiftMoves.from(teleport);
    int level = use.level();
    double share = byLevel(getConfig().durationShareByLevel, level);
    List<LivingRef> targets = RiftArrivals.nearest(from, byLevel(getConfig().radiusByLevel, level),
        byLevel(getConfig().targetsByLevel, level), LivingRef.class, (LivingRef living) -> hostile(player, living));
    for (LivingRef target : targets) {
      AdaptApi.scheduler().runEntity(target, () -> {
        for (EffectInstance effect : shed) {
          target.addEffect(EffectInstance.of(effect.type(), stretched(effect, share), effect.amplifier()));
        }
      });
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Rgb color = BrewFx.color(shed);
    FxArgs args = FxArgs.builder().color("color", color).integer("count", targets.size()).build();
    cue(from.add(0D, 1D, 0D), new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.burst(Particles.REVERSE_PORTAL, 6, 0.4D).sound(Id.minecraft("entity.splash_potion.break"), 0.7F, 0.8F);
          RiftCues.ringRig(this, from, player, 0.2D, 0.9D);
        });
    int landed = 0;
    for (LivingRef target : targets) {
      if (landed++ >= ACCENT_CAP) {
        break;
      }
      FxArgs land = FxArgs.builder().color("color", color).flag("land", true).build();
      cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE, land), FxPriority.COMBAT,
          FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 4, 0.3D));
    }
    return Outcome.INSTANT;
  }

  private boolean hostile(PlayerRef player, LivingRef living) {
    if (living.uuid().equals(player.uuid())) {
      return false;
    }
    if (living instanceof PlayerRef other) {
      return canPVP(player, other.location()) && TargetRules.harmable(this, player, other);
    }
    return (living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY)) && canPVE(player, living)
        && TargetRules.harmable(this, player, living) && !isProtectedFriendly(player, living);
  }

  private static int stretched(EffectInstance effect, double share) {
    return effect.isInfinite() ? EffectInstance.INFINITE : Math.max(1, (int) Math.round(effect.durationTicks() * share));
  }

  @ConfigDescription("A Phase Step blink or pearl landing moves your harmful effects onto the hostile creatures where you stood.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius in blocks round the departure point that takes the effects, at levels 1, 2 and 3.", impact = "Higher values reach creatures farther from where you left.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Most creatures that take the effects, at levels 1, 2 and 3.", impact = "Higher values hand the effects to more creatures.")
    int[] targetsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Share of each effect's remaining time its new bearer gets, at levels 1, 2 and 3.", impact = "Higher values keep the effects on the creatures longer.")
    double[] durationShareByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Effects a blink strips from you and moves.", impact = "Adding an effect makes it movable; removing one leaves it on you.")
    String[] harmfulEffects = {"minecraft:poison", "minecraft:wither", "minecraft:slowness", "minecraft:weakness",
        "minecraft:mining_fatigue", "minecraft:hunger", "minecraft:nausea", "minecraft:blindness", "minecraft:darkness"};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
