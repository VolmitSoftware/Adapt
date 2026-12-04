package art.arcane.adapt.content.mutation.pairs.excavation;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Brewing, first ability: with a splash potion in the off hand, Clod Hurler's clods carry it to what
 * they hit. One potion coats a few clods.
 */
public final class PotionClods extends PairAbility<PotionClods.Config> {
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");
  private static final Map<String, EffectInstance> VANILLA = Map.of(
      "poison", EffectInstance.of(Id.minecraft("poison"), 900, 0),
      "slowness", EffectInstance.of(Id.minecraft("slowness"), 1800, 0),
      "weakness", EffectInstance.of(Id.minecraft("weakness"), 1800, 0),
      "harming", EffectInstance.of(Id.minecraft("instant_damage"), 1, 0),
      "healing", EffectInstance.of(Id.minecraft("instant_health"), 1, 0),
      "slow_falling", EffectInstance.of(Id.minecraft("slow_falling"), 1800, 0),
      "turtle_master", EffectInstance.of(Id.minecraft("slowness"), 400, 3));
  private final Map<UUID, Charge> charges = new ConcurrentHashMap<>();

  private record Charge(List<EffectInstance> effects, int left) {
  }

  public PotionClods(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().clodsPerPotionByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().lengthByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false, hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charges.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Clods.Hit hit = context(Clods.Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Charge charge = charges.get(player.uuid());
    if (charge == null || charge.left() <= 0) {
      charge = uncork(player, use.level());
      if (charge == null) {
        return Outcome.MISSED;
      }
    }
    for (EffectInstance effect : charge.effects()) {
      hit.target().addEffect(effect);
    }
    charges.put(player.uuid(), new Charge(charge.effects(), charge.left() - 1));
    cue(hit.target().location().add(0D, 1D, 0D), new FxCue(Id.adapt("excavation/potion_splash"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.WITCH, 10, 0, 0.3D, 0, 0.4D, 0.05D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  /** Spends one splash potion from the off hand into a fresh coat, or null with none there. */
  private Charge uncork(PlayerRef player, int level) {
    ItemRef off = player.inventory().offHand();
    if (off == null || off.isEmpty() || !SPLASH_POTION.equals(off.type())) {
      return null;
    }
    List<EffectInstance> effects = effects(off.potionContents().orElse(PotionContents.EMPTY),
        byLevel(getConfig().lengthByLevel, level));
    if (effects.isEmpty()) {
      return null;
    }
    if (off.amount() > 1) {
      off.setAmount(off.amount() - 1);
      player.inventory().setOffHand(off);
    } else {
      player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    }
    return new Charge(effects, byLevel(getConfig().clodsPerPotionByLevel, level));
  }

  /** The potion's effects at {@code length} of their duration: its custom effects, else the vanilla potion's. */
  static List<EffectInstance> effects(PotionContents contents, double length) {
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : contents.customEffects()) {
      effects.add(scaled(effect, length));
    }
    Id potion = contents.potion();
    if (effects.isEmpty() && potion != null && potion.isMinecraft()) {
      String path = potion.path();
      boolean strong = path.startsWith("strong_");
      boolean extended = path.startsWith("long_");
      EffectInstance base = VANILLA.get(path.replace("strong_", "").replace("long_", ""));
      if (base != null) {
        int duration = extended ? (base.durationTicks() * 8) / 3 : strong ? base.durationTicks() / 2 : base.durationTicks();
        effects.add(scaled(EffectInstance.of(base.type(), duration, base.amplifier() + (strong ? 1 : 0)), length));
      }
    }
    return effects;
  }

  private static EffectInstance scaled(EffectInstance effect, double length) {
    if (effect.isInfinite() || effect.durationTicks() <= 1) {
      return effect;
    }
    return EffectInstance.of(effect.type(), Math.max(1, (int) Math.round(effect.durationTicks() * length)),
        effect.amplifier());
  }

  @ConfigDescription("Clod Hurler's clods carry the splash potion in your off hand to what they hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Clods one splash potion coats at levels 1, 2 and 3.", impact = "Higher values stretch each potion over more throws.")
    int[] clodsPerPotionByLevel = {1, 2, 3};
    @ConfigDoc(value = "Share of the potion's normal effect length a clod gives at levels 1, 2 and 3.", impact = "Higher values make coated clods last longer on their target.")
    double[] lengthByLevel = {0.5D, 0.75D, 1D};
  }
}
