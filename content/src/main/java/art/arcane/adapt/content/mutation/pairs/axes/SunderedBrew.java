package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Brewing, third ability: an axe swing that lands on a target carrying its full Sunder stacks deepens
 * every harmful effect on it by one level, cuts its good effects short, and from the second level clears the longest
 * of them, which at the third level comes back as its opposite.
 */
public final class SunderedBrew extends PairAbility<SunderedBrew.Config> {
  private static final Map<Id, Id> OPPOSITES = Map.of(
      Id.minecraft("speed"), Id.minecraft("slowness"),
      Id.minecraft("strength"), Id.minecraft("weakness"),
      Id.minecraft("regeneration"), Id.minecraft("poison"),
      Id.minecraft("resistance"), Id.minecraft("mining_fatigue"));
  private static final Rgb STRIPPED = new Rgb(138, 138, 138);
  private final Map<UUID, Map<Id, Deepened>> deepened = new ConcurrentHashMap<>();

  public SunderedBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    requires(SunderingCleave.ID);
  }

  /** An effect this ability raised: the level it had before, the level it holds now and when it last grew. */
  private record Deepened(int original, int raised, long at) {
  }

  @Override
  protected void onRuntimeActivated() {
    AxesKit.onCleave(this, (PlayerRef player, SunderingCleave.Cleave swing) -> {
      if (getActiveLevel(player) <= 0) {
        return;
      }
      int cap = AxesKit.sunderCap(player);
      List<LivingRef> struck = new ArrayList<>();
      struck.add(swing.primary());
      struck.addAll(swing.arcTargets());
      for (LivingRef target : struck) {
        if (AxesKit.sunderStacks(player, target) >= cap && target.isValid() && !target.isDead()) {
          fire(player, target, target.location(), Mutations.farmed(player, target));
        }
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    deepened.remove(e.entity().uuid());
  }

  @Override
  public void unregister() {
    deepened.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    int level = use.level();
    List<EffectInstance> harmful = new ArrayList<>();
    List<EffectInstance> good = new ArrayList<>();
    for (EffectInstance effect : target.effects()) {
      if (effect.isInfinite()) {
        continue;
      }
      EffectCategory category = AdaptApi.platform().host().registries().effectCategory(effect.type());
      if (category == EffectCategory.HARMFUL) {
        harmful.add(effect);
      } else if (category == EffectCategory.BENEFICIAL) {
        good.add(effect);
      }
    }
    int raised = deepen(target, harmful);
    boolean cleared = false;
    Id turned = null;
    if (!good.isEmpty()) {
      EffectInstance longest = good.get(0);
      for (EffectInstance effect : good) {
        if (effect.durationTicks() > longest.durationTicks()) {
          longest = effect;
        }
      }
      double keep = Math.max(0D, 1D - byLevel(config.cutByLevel, level));
      cleared = level >= config.clearLevel;
      for (EffectInstance effect : good) {
        target.removeEffect(effect.type());
        if (cleared && effect == longest) {
          turned = level >= config.invertLevel ? invert(target, effect) : null;
          continue;
        }
        int left = (int) Math.round(effect.durationTicks() * keep);
        if (left > 0) {
          target.addEffect(EffectInstance.of(effect.type(), left, effect.amplifier()).withAmbient(effect.ambient())
              .withParticles(effect.particles()).withIcon(effect.icon()));
        }
      }
    }
    if (raised == 0 && good.isEmpty()) {
      return Outcome.MISSED;
    }
    Rgb from = BrewFx.color(harmful.isEmpty() ? good : harmful);
    Rgb to = turned == null ? STRIPPED : BrewFx.color(turned);
    AxesKit.cue(this, target, AxesDeclarations.CUE_SUNDERED_BREW,
        FxArgs.builder().color("from", from).color("to", to).integer("raised", raised)
            .flag("cleared", cleared).number("height", target.height()).build(),
        FxPriority.COMBAT, use.player(), () -> AxesKit.plainSound(this, target.location(), use.player(),
            Id.minecraft("block.glass.break"), 0.6F, 1.4F));
    return Outcome.QUIET;
  }

  /**
   * Raises each harmful effect one level over what it was and lengthens it, at most once per effect per interval; the
   * level never passes one over the original, nor the top level. Returns how many effects changed.
   */
  private int deepen(LivingRef target, List<EffectInstance> harmful) {
    Config config = getConfig();
    long now = System.currentTimeMillis();
    Map<Id, Deepened> marks = deepened.computeIfAbsent(target.uuid(), (UUID key) -> new ConcurrentHashMap<>());
    int changed = 0;
    for (EffectInstance effect : harmful) {
      Deepened before = marks.get(effect.type());
      if (before != null && now - before.at() < config.deepenIntervalMillis) {
        continue;
      }
      int original = before != null && before.raised() == effect.amplifier() ? before.original() : effect.amplifier();
      int amplifier = Math.max(effect.amplifier(), Math.min(original + 1, config.maxAmplifier));
      int ticks = effect.durationTicks() + (int) Math.round(config.deepenSeconds * 20D);
      target.removeEffect(effect.type());
      target.addEffect(EffectInstance.of(effect.type(), ticks, amplifier).withAmbient(effect.ambient())
          .withParticles(effect.particles()).withIcon(effect.icon()));
      marks.put(effect.type(), new Deepened(original, amplifier, now));
      changed++;
    }
    return changed;
  }

  /** Puts the opposite of {@code cleared} on {@code target} for a few seconds; null when it has none. */
  private @Nullable Id invert(LivingRef target, EffectInstance cleared) {
    Id opposite = OPPOSITES.get(cleared.type());
    if (opposite == null) {
      return null;
    }
    int amplifier = Math.min(cleared.amplifier(), getConfig().invertMaxAmplifier);
    target.addEffect(EffectInstance.of(opposite, (int) Math.round(getConfig().invertSeconds * 20D), amplifier));
    return opposite;
  }

  @ConfigDescription("Axe hits on a fully Sundered target deepen its harmful effects, cut its good ones short and turn one against it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each good effect's remaining time a hit takes at levels 1, 2 and 3.", impact = "Higher values strip buffs faster.")
    double[] cutByLevel = {0.15D, 0.20D, 0.25D};
    @ConfigDoc(value = "Level from which a hit clears the longest good effect.", impact = "Lower values unlock the clear sooner.")
    int clearLevel = 2;
    @ConfigDoc(value = "Level from which a cleared effect comes back as its opposite.", impact = "Lower values unlock the turn sooner.")
    int invertLevel = 3;
    @ConfigDoc(value = "Shortest time between deepenings of one effect on one creature, in milliseconds.", impact = "Higher values slow how fast effects stack up.")
    long deepenIntervalMillis = 3_000L;
    @ConfigDoc(value = "Seconds a deepening adds to the effect.", impact = "Higher values keep deepened effects longer.")
    double deepenSeconds = 2D;
    @ConfigDoc(value = "Highest amplifier a deepening reaches, 2 being level III.", impact = "Higher values let effects climb further.")
    int maxAmplifier = 2;
    @ConfigDoc(value = "Seconds the opposite of a cleared effect lasts.", impact = "Higher values keep the turned effect longer.")
    double invertSeconds = 4D;
    @ConfigDoc(value = "Highest amplifier the opposite effect takes, 1 being level II.", impact = "Higher values turn strong buffs into strong curses.")
    int invertMaxAmplifier = 1;
  }
}
