package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Brewing, first ability: while wet, harmful effects run down faster and, at the top level, mob and
 * world ones wash off; effects from your own brews gain time, stop running down, and rise a level after a long soak.
 */
public final class RainDilution extends PairAbility<RainDilution.Config> {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final int TICKS_PER_SECOND = 20;
  private static final long TICK_MILLIS = 1000L;
  private final Map<UUID, Long> wetSince = new ConcurrentHashMap<>();
  private final Map<UUID, Map<Id, Integer>> raised = new ConcurrentHashMap<>();

  public RainDilution(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    setInterval(TICK_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
    statLore(v, "+" + Format.f(byLevel(getConfig().gainByLevel, level), 2) + " s", 2);
    statLore(v, Format.duration(getConfig().riseAfterMillis, 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> soak(player));
      }
    }
  }

  @Override
  public void unregister() {
    wetSince.clear();
    raised.clear();
    super.unregister();
  }

  void soak(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !SeaborneKit.wet(player)) {
      wetSince.remove(player.uuid());
      return;
    }
    Config config = getConfig();
    long now = System.currentTimeMillis();
    long soaked = now - wetSince.computeIfAbsent(player.uuid(), (UUID ignored) -> now);
    boolean rises = level >= config.riseFromLevel && soaked >= config.riseAfterMillis;
    int extraWear = (int) Math.round((byLevel(config.drainByLevel, level) - 1D) * TICKS_PER_SECOND);
    int gain = (int) Math.round(byLevel(config.gainByLevel, level) * TICKS_PER_SECOND)
        + (level >= config.holdFromLevel ? TICKS_PER_SECOND : 0);
    Set<Id> brewed = new HashSet<>();
    for (EffectInstance own : Brews.runningBrews(player)) {
      brewed.add(own.type());
    }
    forgetEnded(player, brewed);
    boolean washed = false;
    boolean lifted = false;
    Rgb tint = null;
    for (EffectInstance effect : List.copyOf(player.effects())) {
      if (effect.isInfinite() || ignored(effect.type())) {
        continue;
      }
      EffectCategory category = AdaptApi.platform().host().registries().effectCategory(effect.type());
      if (category == EffectCategory.HARMFUL) {
        if (level >= config.cleanseFromLevel && EffectOwners.owner(player, effect.type()) == null) {
          player.removeEffect(effect.type());
          washed = true;
          tint = BrewFx.color(effect.type());
        } else {
          wear(player, effect, effect.durationTicks() - extraWear);
        }
      } else if (category == EffectCategory.BENEFICIAL && brewed.contains(effect.type())) {
        int amplifier = effect.amplifier();
        if (rises && risable(player, effect)) {
          amplifier++;
          raised.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>()).put(effect.type(), amplifier);
          lifted = true;
          tint = BrewFx.color(effect.type());
        }
        int duration = Math.min(Math.max(config.maxTicks, effect.durationTicks()), effect.durationTicks() + gain);
        if (duration != effect.durationTicks() || amplifier != effect.amplifier()) {
          player.removeEffect(effect.type());
          player.addEffect(EffectInstance.of(effect.type(), duration, amplifier).withAmbient(effect.ambient())
              .withParticles(effect.particles()).withIcon(effect.icon()));
        }
      }
    }
    if (washed || lifted) {
      sing(player, washed, lifted, tint);
    }
  }

  /** Re-adds {@code effect} with {@code duration}, keeping who applied it so a later pass still knows its source. */
  private static void wear(PlayerRef player, EffectInstance effect, int duration) {
    UUID owner = EffectOwners.owner(player, effect.type());
    int chain = EffectOwners.chain(player, effect.type());
    player.removeEffect(effect.type());
    if (duration > 0) {
      player.addEffect(EffectInstance.of(effect.type(), duration, effect.amplifier())
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
      if (owner != null) {
        EffectOwners.record(player, effect.type(), owner, chain);
      }
    }
  }

  private boolean ignored(Id type) {
    for (String kept : getConfig().untouchedEffects) {
      if (type.equals(Id.tryParse(kept))) {
        return true;
      }
    }
    return false;
  }

  private boolean risable(PlayerRef player, EffectInstance effect) {
    Config config = getConfig();
    for (String fixed : config.unraisedEffects) {
      if (effect.type().equals(Id.tryParse(fixed))) {
        return false;
      }
    }
    if (RESISTANCE.equals(effect.type()) && effect.amplifier() >= config.resistanceMaxAmplifier) {
      return false;
    }
    Integer done = raised.getOrDefault(player.uuid(), Map.of()).get(effect.type());
    return done == null || effect.amplifier() < done;
  }

  /** Drops the rise record of every effect that has ended, so the next brew of it can rise once again. */
  private void forgetEnded(PlayerRef player, Set<Id> brewed) {
    Map<Id, Integer> done = raised.get(player.uuid());
    if (done == null) {
      return;
    }
    done.keySet().removeIf((Id type) -> !brewed.contains(type) || player.effect(type) == null);
    if (done.isEmpty()) {
      raised.remove(player.uuid());
    }
  }

  private void sing(PlayerRef player, boolean washed, boolean lifted, @Nullable Rgb tint) {
    Rgb color = tint == null ? new Rgb(90, 150, 230) : tint;
    FxArgs args = FxArgs.builder().flag("wash", washed).flag("rise", lifted).color("color", color).build();
    cue(player.location(), new FxCue(SeaborneDeclarations.Cues.RAIN_DILUTION, args), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 1F), 8, 0.3D, 0.6D, 0.3D, 0D, 0D)
            .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.3F, 1.6F));
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("While you are wet, harmful effects wear off faster and, at the top level, mob and world ones are removed; effects from your own brews gain time, stop running down, and after a long soak rise a level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as fast harmful effects wear off while wet at levels 1, 2 and 3.", impact = "Higher values clear poisons and the like faster.")
    double[] drainByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Seconds your own brewed effects gain for each second you stay wet, at levels 1, 2 and 3.", impact = "Higher values stretch your buffs more.")
    double[] gainByLevel = {0.25D, 0.5D, 1D};
    @ConfigDoc(value = "First level at which your own brewed effects stop running down while you are wet.", impact = "Lower values give the hold at earlier levels.")
    int holdFromLevel = 2;
    @ConfigDoc(value = "First level at which harmful effects from mobs and the world are removed while wet; effects from players still run down.", impact = "Lower values give the cleanse at earlier levels.")
    int cleanseFromLevel = 3;
    @ConfigDoc(value = "First level at which your own brewed buffs rise one level after a long soak.", impact = "Lower values give the rise at earlier levels.")
    int riseFromLevel = 3;
    @ConfigDoc(value = "Milliseconds you must stay wet before your brewed buffs rise a level.", impact = "Lower values raise buffs sooner.")
    long riseAfterMillis = 10_000L;
    @ConfigDoc(value = "Highest amplifier Resistance can rise to; 1 is Resistance II.", impact = "Higher values let Resistance rise further.")
    int resistanceMaxAmplifier = 1;
    @ConfigDoc(value = "Longest an effect can be stretched to, in ticks.", impact = "Higher values let buffs grow longer.")
    int maxTicks = 9600;
    @ConfigDoc(value = "Effects this ability never changes, such as Bad Omen.", impact = "Add effect ids to protect them from draining and cleansing.")
    String[] untouchedEffects = {"minecraft:bad_omen", "minecraft:raid_omen", "minecraft:trial_omen", "minecraft:hero_of_the_village"};
    @ConfigDoc(value = "Brewed buffs that never rise a level.", impact = "Add effect ids to keep them at the level they were brewed.")
    String[] unraisedEffects = {"minecraft:invisibility"};
  }
}
