package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.BrewingBrews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Blocking leading Brewing, second ability: a landed bash breaks a harmful splash or lingering potion from the hotbar on
 * the target. The target takes a splash dose, and a long lingering cloud settles over it whose lasting effects reach
 * creatures one level past their brewed maximum; players get the brewed level and a shorter cloud.
 */
public final class TinctureBash extends ShieldAbility<TinctureBash.Config> {
  static final String LANG = "mutated.signature.blocking.brewing.second.";
  public static final PlayerPreference<PotionSlot> POTION_SLOT = PlayerPreference.of("potion-slot", PotionSlot.class,
      PotionSlot.FIRST_FOUND, slotChoices()).labelled(Text.key(LANG + "potion_slot"));
  private static final int HOTBAR = 9;
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private final Map<Long, Cloud> clouds = new ConcurrentHashMap<>();
  private final AtomicLong nextCloud = new AtomicLong();

  public TinctureBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dragon_breath"), Hook.BASH);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, POTION_SLOT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().durationMultiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.f(getConfig().radius, 0), 2);
  }

  @Override
  public void unregister() {
    for (Cloud cloud : List.copyOf(clouds.values())) {
      end(cloud);
    }
    super.unregister();
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (potionSlot(striker) >= 0) {
      fire(striker, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    int slot = potionSlot(p);
    if (target == null || slot < 0 || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    ItemRef potion = p.inventory().item(slot);
    List<EffectInstance> effects = Brews.effects(potion);
    Rgb color = BrewFx.color(potion);
    Brews.useUp(p, slot);
    Brews.dose(this, p, target, effects);
    Loc at = target.location();
    Config c = getConfig();
    boolean lasting = effects.stream().anyMatch((EffectInstance effect) -> !Brews.instant(effect.type()));
    int mobTicks = lasting ? (int) Math.round(c.vanillaCloudTicks * byLevel(c.durationMultiplierByLevel, use.level()))
        : c.vanillaCloudTicks;
    int playerTicks = lasting ? (int) Math.round(c.vanillaCloudTicks * c.playerDurationMultiplier) : c.vanillaCloudTicks;
    EntityRef entity = CloudPort.current().spawnCloud(at, PotionContents.EMPTY.withColor(color), c.radius, mobTicks, p);
    Cloud cloud = new Cloud(nextCloud.incrementAndGet(), p, at, effects, mobTicks, playerTicks, entity);
    clouds.put(cloud.id, cloud);
    cloud.task = AdaptApi.scheduler().repeatAt(at, () -> pulse(cloud), c.pulseTicks, c.pulseTicks);
    GuardFx.cue(this, at, BlockingDeclarations.CUE_TINCTURE_BASH, FxArgs.builder().color("potion", color)
            .vector("direction", at.position().subtract(p.location().position()).withY(0D))
            .number("radius", c.radius).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(color, 0.8F), 10, 0D, target.height() * 0.6D, 0D, 0.4D, 0.05D)
            .dustBurst(SkillMaterial.BLOCKING_GLASS, 4, 0.3D, 0.6F)
            .sound(SPLASH_BREAK, 0.9F, 1.0F));
    return Outcome.QUIET;
  }

  /**
   * Applies the cloud's lasting effects to every creature inside once per reapply delay, and its instant ones while the
   * cloud is within its vanilla life. Ends the cloud at its creature life, or at its player life when no creature is
   * inside.
   */
  void pulse(Cloud cloud) {
    Config c = getConfig();
    cloud.age += c.pulseTicks;
    if (cloud.age > cloud.mobTicks || !cloud.striker.isValid()) {
      end(cloud);
      return;
    }
    boolean creatures = false;
    double radius = c.radius;
    for (EntityRef entity : cloud.center.world().nearbyEntities(cloud.center.position(), radius, radius / 2D + 1D, radius)) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(cloud.striker.uuid()) || !living.isValid()
          || living.isDead() || horizontal(cloud.center, living.location()) > radius
          || !TargetRules.harmable(this, cloud.striker, living)) {
        continue;
      }
      boolean creature = !(living instanceof PlayerRef);
      creatures |= creature;
      Integer last = cloud.dosed.get(living.uuid());
      if (last != null && cloud.age - last < c.reapplyTicks) {
        continue;
      }
      cloud.dosed.put(living.uuid(), cloud.age);
      List<EffectInstance> given = new ArrayList<>();
      for (EffectInstance effect : cloud.effects) {
        if (Brews.instant(effect.type())) {
          if (cloud.age <= c.vanillaCloudTicks) {
            instant(cloud.striker, living, effect);
            given.add(effect);
          }
          continue;
        }
        int ticks = effect.isInfinite() ? EffectInstance.INFINITE : Math.max(1, effect.durationTicks() / c.lingerDivisor);
        EffectInstance pulsed = EffectInstance.of(effect.type(), ticks, amplifier(effect, creature));
        Brews.give(living, pulsed);
        given.add(pulsed);
      }
      if (!given.isEmpty()) {
        BrewHits.record(cloud.striker, living, given);
      }
    }
    if (!creatures && cloud.age > cloud.playerTicks) {
      end(cloud);
    }
  }

  /** The level a pulse gives: one past the brewed maximum on a creature, never above it on a player. */
  static int amplifier(EffectInstance effect, boolean creature) {
    int brewed = BrewingBrews.maxBrewedLevel(effect.type());
    if (brewed < 0) {
      return effect.amplifier();
    }
    return creature ? Math.max(effect.amplifier(), Math.min(brewed + 1, effect.amplifier() + 1))
        : Math.min(effect.amplifier(), brewed);
  }

  /** An instant effect at the brewed level, at vanilla's cloud share of a drink's strength. */
  private void instant(PlayerRef striker, LivingRef living, EffectInstance effect) {
    double share = getConfig().instantCloudShare;
    int level = Math.min(4, effect.amplifier());
    if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
      living.damage(6D * (1 << level) * share, Id.minecraft("magic"), striker);
    } else if (Brews.INSTANT_HEALTH.equals(effect.type())) {
      living.heal(4D * (1 << level) * share);
    }
  }

  private static double horizontal(Loc a, Loc b) {
    double dx = a.x() - b.x();
    double dz = a.z() - b.z();
    return Math.sqrt(dx * dx + dz * dz);
  }

  private void end(Cloud cloud) {
    if (clouds.remove(cloud.id) == null) {
      return;
    }
    if (cloud.task != null) {
      cloud.task.cancel();
    }
    if (cloud.entity != null && cloud.entity.isValid()) {
      cloud.entity.remove();
    }
  }

  /** The hotbar slot of the harmful splash or lingering potion the bash spends, or -1. */
  int potionSlot(PlayerRef p) {
    PotionSlot chosen = chosenSlot(p);
    if (chosen != PotionSlot.FIRST_FOUND) {
      int slot = chosen.ordinal() - 1;
      return bashable(p.inventory().item(slot)) ? slot : -1;
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (bashable(p.inventory().item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  /** The preference is saved on the mutation ability that holds this slot, not on the signature. */
  private PotionSlot chosenSlot(PlayerRef p) {
    MutationSlot slot = getSlot();
    Adaptation<?> ability = AdaptApi.content().adaptation(slot.pair().child(slot.adaptationKey())).orElse(null);
    return ability == null ? POTION_SLOT.defaultValue() : ability.preference(p, POTION_SLOT);
  }

  private static boolean bashable(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    Id type = item.type();
    return (Potions.Type.SPLASH.material().equals(type) || Potions.Type.LINGERING.material().equals(type))
        && Brews.anyHarmful(Brews.effects(item));
  }

  private static List<PlayerPreference.Choice<PotionSlot>> slotChoices() {
    List<PlayerPreference.Choice<PotionSlot>> choices = new ArrayList<>();
    for (PotionSlot slot : PotionSlot.values()) {
      choices.add(new PlayerPreference.Choice<>(slot, Text.key(LANG + slot.name().toLowerCase(Locale.ROOT)),
          Id.minecraft("splash_potion"), 1));
    }
    return choices;
  }

  /** Which hotbar slot the bash takes its potion from: the first harmful one found, or one fixed slot. */
  public enum PotionSlot {
    FIRST_FOUND, SLOT_1, SLOT_2, SLOT_3, SLOT_4, SLOT_5, SLOT_6, SLOT_7, SLOT_8, SLOT_9
  }

  /** A bashed potion's cloud and who it has dosed, at which cloud age. */
  static final class Cloud {
    final long id;
    final PlayerRef striker;
    final Loc center;
    final List<EffectInstance> effects;
    final int mobTicks;
    final int playerTicks;
    final @Nullable EntityRef entity;
    final Map<UUID, Integer> dosed = new HashMap<>();
    @Nullable TaskHandle task;
    int age;

    Cloud(long id, PlayerRef striker, Loc center, List<EffectInstance> effects, int mobTicks, int playerTicks,
          @Nullable EntityRef entity) {
      this.id = id;
      this.striker = striker;
      this.center = center;
      this.effects = List.copyOf(effects);
      this.mobTicks = mobTicks;
      this.playerTicks = playerTicks;
      this.entity = entity;
    }
  }

  @ConfigDescription("A bash breaks a harmful splash or lingering potion from your hotbar on the target as a long, stronger cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times vanilla's cloud life the cloud lasts while creatures stand in it, at levels 1, 2 and 3.", impact = "Higher values keep the cloud longer.")
    double[] durationMultiplierByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "How many times vanilla's cloud life the cloud lasts when only players stand in it.", impact = "Higher values keep the cloud longer in player fights.")
    double playerDurationMultiplier = 1.5D;
    @ConfigDoc(value = "Radius of the cloud in blocks.", impact = "Higher values catch more of a pack.")
    double radius = 3D;
    @ConfigDoc(value = "Life of a vanilla lingering cloud in ticks; Harming and Healing clouds keep it.", impact = "Match the server's lingering cloud life.")
    int vanillaCloudTicks = 600;
    @ConfigDoc(value = "Ticks between cloud pulses.", impact = "Lower values check for creatures more often.")
    int pulseTicks = 5;
    @ConfigDoc(value = "Ticks before the cloud doses the same creature again, as vanilla's reapply delay.", impact = "Lower values refresh effects more often.")
    int reapplyTicks = 20;
    @ConfigDoc(value = "A lingering cloud gives this fraction of the potion's length per dose: the length is divided by it.", impact = "Lower values give longer effects per dose.")
    int lingerDivisor = 4;
    @ConfigDoc(value = "Share of a drink's Harming or Healing a cloud dose gives, as vanilla's clouds do.", impact = "Higher values make instant clouds hit harder.")
    double instantCloudShare = 0.5D;
  }
}
