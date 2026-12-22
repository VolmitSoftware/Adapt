package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Brewing, third ability: a Skyrunner high jump with splash or lingering potions in the Alchemist's
 * Bandolier throws a volley at the top of the jump. Each bottle is a different potion where the bandolier has them and
 * goes at a different creature: harmful ones at hostiles, beneficial ones at your own pets and golems, or at your feet
 * when none are near. Every bottle drops straight down and bursts wider than a normal throw.
 */
public final class ApexVolley extends PairAbility<ApexVolley.Config> {
  private static final Id CUE = Id.adapt("agility/apex_volley");
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final double VANILLA_RADIUS = 4D;
  private static final int SCAN = 36;
  private final Map<UUID, Long> rising = playerState();
  private final AgilityMoves.HighJumpSpotter jumps = new AgilityMoves.HighJumpSpotter(this, true, this::watching, this::rise);

  public ApexVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bottlesByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0) + " blocks", 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  private boolean watching(PlayerRef player) {
    return getActiveLevel(player) > 0 && !AlchemistsBandolier.slots(player, ApexVolley::bottle, 1).isEmpty();
  }

  private void rise(PlayerRef player) {
    rising.put(player.uuid(), AgilityMoves.now());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Long jumpedAt = rising.get(player.uuid());
    if (jumpedAt == null || e.to().y() > e.from().y()) {
      return;
    }
    rising.remove(player.uuid());
    if (AgilityMoves.now() - jumpedAt <= getConfig().apexTicks && !player.isOnGround() && e.from().sameWorld(e.to())) {
      fire(player, null, e.to(), false);
    }
  }

  private static boolean bottle(ItemRef potion) {
    return SPLASH.equals(potion.type()) || LINGERING.equals(potion.type());
  }

  /** One bottle chosen for the volley and where it will drop; a null target means the thrower's own feet. */
  private record Pick(AlchemistsBandolier.Loaded loaded, @Nullable LivingRef target) {
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double range = byLevel(getConfig().rangeByLevel, level);
    List<Pick> picks = choose(player, (int) byLevel(getConfig().bottlesByLevel, level), range);
    double radius = WitchsShelf.splashRadius(player, VANILLA_RADIUS) * getConfig().radiusScale;
    List<AlchemistsBandolier.Loaded> spent = new ArrayList<>();
    int order = 0;
    for (Pick pick : picks) {
      Loc at = pick.target() == null ? player.location() : pick.target().location().add(0D, getConfig().dropHeight, 0D);
      ProjectileRef launched = WitchsShelf.splashAt(player, at, pick.loaded().potion(), radius);
      if (launched == null) {
        continue;
      }
      spent.add(pick.loaded());
      Rgb color = pick.loaded().potion().potionContents().map(PotionContents::color).orElse(null);
      Loc land = pick.target() == null ? player.location() : pick.target().location();
      cue(player.location(), new FxCue(CUE, FxArgs.builder().color("potion", color == null ? SkillMaterial.BREWING_GLASS : color)
          .vector("to", land.position()).integer("order", order++).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.burst(Particles.WITCH, 4, 0.3D).sound(Sounds.ENTITY_WITCH_THROW, 0.6F, 1.1F));
    }
    if (spent.isEmpty()) {
      return Outcome.MISSED;
    }
    spent.sort(Comparator.comparingInt(AlchemistsBandolier.Loaded::slot).thenComparingInt(AlchemistsBandolier.Loaded::index).reversed());
    for (AlchemistsBandolier.Loaded loaded : spent) {
      loaded.bandolier().replace(player, loaded, AdaptApi.platform().host().items().empty());
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** Up to {@code most} different potions from the bandolier, each paired with a creature no other bottle has. */
  private List<Pick> choose(PlayerRef player, int most, double range) {
    List<AlchemistsBandolier.Loaded> slots = AlchemistsBandolier.slots(player, ApexVolley::bottle, SCAN);
    List<LivingRef> hostiles = null;
    List<LivingRef> allies = null;
    Set<String> seen = new HashSet<>();
    Set<UUID> used = new HashSet<>();
    List<Pick> picks = new ArrayList<>();
    for (AlchemistsBandolier.Loaded loaded : slots) {
      if (picks.size() >= most) {
        break;
      }
      List<EffectInstance> effects = BrewingDoses.effects(loaded.potion());
      if (effects.isEmpty() || !seen.add(signature(effects))) {
        continue;
      }
      if (Brews.anyHarmful(effects)) {
        hostiles = hostiles == null ? hostiles(player, range) : hostiles;
        LivingRef target = unused(hostiles, used);
        if (target != null) {
          used.add(target.uuid());
          picks.add(new Pick(loaded, target));
        }
      } else {
        allies = allies == null ? allies(player, range) : allies;
        LivingRef target = unused(allies, used);
        if (target != null) {
          used.add(target.uuid());
        }
        picks.add(new Pick(loaded, target));
      }
    }
    return picks;
  }

  private static @Nullable LivingRef unused(List<LivingRef> pool, Set<UUID> used) {
    for (LivingRef candidate : pool) {
      if (!used.contains(candidate.uuid())) {
        return candidate;
      }
    }
    return null;
  }

  private static String signature(List<EffectInstance> effects) {
    List<String> parts = new ArrayList<>();
    for (EffectInstance effect : effects) {
      parts.add(effect.type() + "/" + effect.amplifier());
    }
    parts.sort(Comparator.naturalOrder());
    return String.join(",", parts);
  }

  /** Hostile creatures in line of sight within {@code range} that the player may hurt, nearest first. */
  private List<LivingRef> hostiles(PlayerRef player, double range) {
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef nearby : player.nearbyEntities(range, range, range)) {
      if (nearby instanceof LivingRef target && WitchsShelf.hostile(target) && canDamageTarget(player, target)
          && player.location().distance(target.location()) <= range && player.hasLineOfSight(target)) {
        found.add(target);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef target) -> player.location().distanceSquared(target.location())));
    return found;
  }

  /** The player's own pets and golems within {@code range}, nearest first. */
  private static List<LivingRef> allies(PlayerRef player, double range) {
    List<LivingRef> found = new ArrayList<>();
    Set<UUID> seen = new HashSet<>();
    for (EntityRef nearby : player.nearbyEntities(range, range, range)) {
      if (nearby instanceof LivingRef pet && !(pet instanceof PlayerRef) && player.uuid().equals(pet.tameOwner())
          && !pet.isDead() && player.location().distance(pet.location()) <= range && seen.add(pet.uuid())) {
        found.add(pet);
      }
    }
    GolemancyRuntime.registry().ifPresent((GolemRegistry registry) -> {
      for (GolemHandle handle : registry.loadedOf(player.uuid())) {
        MobRef golem = handle.entity();
        if (!handle.isRetired() && !handle.isDormant() && golem != null && golem.isValid() && !golem.isDead()
            && golem.location().sameWorld(player.location()) && player.location().distance(golem.location()) <= range
            && seen.add(golem.uuid())) {
          found.add(golem);
        }
      }
    });
    found.sort(Comparator.comparingDouble((LivingRef target) -> player.location().distanceSquared(target.location())));
    return found;
  }

  @ConfigDescription("A Skyrunner high jump throws potions from your bandolier at the top of the jump, each at a different target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bottles thrown per jump at levels 1, 2 and 3.", impact = "Higher values throw bigger volleys.")
    int[] bottlesByLevel = {1, 2, 3};
    @ConfigDoc(value = "How far a bottle can look for a target at levels 1, 2 and 3, in blocks.", impact = "Higher values reach targets further away.")
    double[] rangeByLevel = {12D, 14D, 16D};
    @ConfigDoc(value = "Burst radius of a volley bottle compared with a normal throw.", impact = "Higher values splash wider.")
    double radiusScale = 1.25D;
    @ConfigDoc(value = "Blocks above its target a bottle starts its fall.", impact = "Higher values drop bottles from higher up.")
    double dropHeight = 2.5D;
    @ConfigDoc(value = "Ticks after the jump the top of the arc is still waited for.", impact = "Higher values allow a longer rise.")
    long apexTicks = 40L;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
