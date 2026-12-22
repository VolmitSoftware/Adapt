package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Hunter leading Brewing, second ability: a hit that takes you low makes you drink the first protective potion from
 * the left of your hotbar at once, stronger the closer to death the hit left you, except against players.
 */
public final class ReflexSwig extends PairAbility<ReflexSwig.Config> {
  private static final Id POTION = Id.minecraft("potion");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Set<DamageCause> FIRE = Set.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);
  private static final int HOTBAR = 9;
  private static final double INSTANT_HEAL = 4D;
  private static final int MAX_INSTANT_LEVEL = 4;
  /** When a player's hit has locked the reflex out until, in wall-clock millis. */
  private final Map<UUID, Long> lockedUntil = new ConcurrentHashMap<>();

  public ReflexSwig(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    setInterval(1000);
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
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healthFractionByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().boostByLevel, level), 2) + "x", 2);
    statLore(v, Format.duration(cooldownMillis(level) * getConfig().playerCooldownMultiplier, 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    lockedUntil.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lockedUntil.remove(e.player().uuid());
  }

  /** While the reflex is ready and a potion waits, a swirl of its colour circles the head for everyone near. */
  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> showReady(player));
      }
    }
  }

  private void showReady(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !ready(player)) {
      return;
    }
    int slot = slot(player, false);
    if (slot < 0) {
      return;
    }
    Rgb color = colorOf(player.inventory().item(slot));
    Loc head = player.eyeLocation().add(0D, 0.35D, 0D);
    cue(head, new FxCue(HunterPairCues.REFLEX_READY, FxArgs.builder().color("color", color).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .dustRing(color, 0.35D, 6, 0.5F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null) {
      return;
    }
    double after = player.health() - e.finalDamage();
    int level = getActiveLevel(player);
    if (after > 0D && after < player.maxHealth() * byLevel(getConfig().healthFractionByLevel, level) && ready(player)) {
      fire(player, null, null, false, e);
    }
  }

  private boolean ready(PlayerRef player) {
    Long until = lockedUntil.get(player.uuid());
    return readyToFire(player) && (until == null || until <= AdaptApi.clock().millis());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDamageEvent e = context(EntityDamageEvent.class);
    boolean fire = e != null && FIRE.contains(e.cause());
    int slot = slot(player, fire);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    boolean fromPlayer = e instanceof EntityDamageByEntityEvent by && by.causingEntity() instanceof PlayerRef
        && !by.causingEntity().uuid().equals(player.uuid());
    double missing = e == null ? 0D : Math.max(0D, Math.min(1D, 1D - (player.health() - e.finalDamage()) / player.maxHealth()));
    double boost = fromPlayer ? getConfig().playerBoost : 1D + (byLevel(getConfig().boostByLevel, use.level()) - 1D) * missing;
    ItemRef potion = player.inventory().item(slot);
    drink(player, potion, boost);
    Brews.useUp(player, slot);
    long cooldown = cooldownMillis(use.level()) * (fromPlayer ? getConfig().playerCooldownMultiplier : 1L);
    if (fromPlayer) {
      lockedUntil.put(player.uuid(), AdaptApi.clock().millis() + cooldown);
    }
    HudStatus.cooldown(player, this, cooldown);
    Rgb color = colorOf(potion);
    Loc mouth = player.eyeLocation().add(0D, -0.15D, 0D);
    cue(mouth, new FxCue(HunterFidelity.CUE_REFLEX_SWIG, FxArgs.builder().color("color", color).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .dustBurst(color, 6, 0.2D, 0.8F)
            .particle(Particles.dust(SkillMaterial.BREWING_GLASS, 0.5F), 2, 0D, 0D, 0D, 0.1D, 0D)
            .sound(Id.minecraft("entity.generic.drink"), 0.7F, 1.2F)
            .sound(Id.minecraft("item.bottle.fill"), 0.5F, 1.2F));
    addStat(player, "hunter.reflex-swig.drinks", 1);
    return Outcome.QUIET;
  }

  /** Applies the potion as drinking would, instant healing and every duration scaled by {@code boost}. */
  private static void drink(PlayerRef player, ItemRef potion, double boost) {
    double heal = 0D;
    List<EffectInstance> given = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(potion)) {
      if (INSTANT_HEALTH.equals(effect.type())) {
        heal += INSTANT_HEAL * (1 << Math.min(MAX_INSTANT_LEVEL, effect.amplifier())) * boost;
      } else if (!Brews.instant(effect.type())) {
        given.add(effect.isInfinite() ? effect : EffectInstance.of(effect.type(),
            Math.max(1, (int) Math.round(effect.durationTicks() * boost)), effect.amplifier())
            .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
      }
    }
    if (heal > 0D) {
      player.heal(heal);
    }
    Brews.apply(player, given, null);
  }

  /** The first hotbar slot from the left holding a protective potion that carries no excluded effect, or -1. */
  private int slot(PlayerRef player, boolean fire) {
    Set<Id> protective = ids(getConfig().protectiveEffects);
    Set<Id> excluded = ids(getConfig().excludedEffects);
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item == null || item.isEmpty() || !POTION.equals(item.type())) {
        continue;
      }
      List<EffectInstance> effects = Brews.effects(item);
      if (Brews.carries(effects, excluded)) {
        continue;
      }
      if (Brews.carries(effects, protective) || (fire && Brews.carries(effects, List.of(FIRE_RESISTANCE)))) {
        return slot;
      }
    }
    return -1;
  }

  private static Set<Id> ids(String[] names) {
    return Arrays.stream(names).map(Id::parse).collect(Collectors.toSet());
  }

  private static Rgb colorOf(ItemRef potion) {
    Rgb color = potion.potionContents().map(PotionContents::color).orElse(null);
    return color == null ? SkillMaterial.BREWING_VAPOUR : color;
  }

  @ConfigDescription("A hit that takes you low makes you drink the first protective potion from the left of your hotbar at once, stronger the lower you were.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your health a hit must leave you below, at levels 1, 2 and 3.", impact = "Higher values drink potions sooner.")
    double[] healthFractionByLevel = {0.5D, 0.5D, 0.6D};
    @ConfigDoc(value = "Most a drink can lengthen its effects and its instant healing, at levels 1, 2 and 3, reached at zero health.", impact = "Higher values make a near-death drink stronger.")
    double[] boostByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Strength multiplier of a drink after a hit from a player.", impact = "Above 1 makes drinks after player hits stronger than the brew.")
    double playerBoost = 1D;
    @ConfigDoc(value = "How many times longer the cooldown lasts after a hit from a player.", impact = "Higher values keep the reflex away longer in duels.")
    long playerCooldownMultiplier = 2L;
    @ConfigDoc(value = "Effects that make a potion protective.", impact = "Adding an effect lets potions with it be drunk by the reflex.")
    String[] protectiveEffects = {"minecraft:instant_health", "minecraft:regeneration", "minecraft:resistance",
        "minecraft:absorption", "minecraft:health_boost"};
    @ConfigDoc(value = "Effects that keep a potion from being drunk by the reflex.", impact = "Adding an effect makes potions with it be skipped.")
    String[] excludedEffects = {"minecraft:slowness"};

    public Config() {
      cooldownMillisByLevel = new long[]{40_000L, 30_000L, 20_000L};
    }
  }
}
