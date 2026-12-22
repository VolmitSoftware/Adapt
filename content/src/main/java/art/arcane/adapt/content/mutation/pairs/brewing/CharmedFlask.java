package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Brewing leading Enchanting, third ability: an enchanted book at the anvil charms a splash or lingering potion the
 * player brewed. Punch and Flame act on what the burst reaches, Power raises Healing and lasting effects (never
 * Harming), Infinity keeps a cloud from shrinking and doubles its life, and Multishot breaks the bottle into three
 * weaker bursts in a fan. Charms live in the bottle's data and act only for the brewer while the mutation is held.
 */
public final class CharmedFlask extends PairAbility<CharmedFlask.Config> {
  static final DataKey<String> CHARMS = DataKey.adapt("potion_charms", DataCodecs.STRING);
  private static final DataKey<String> LORE = DataKey.adapt("potion_charms_lore", DataCodecs.STRING);
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final int SPLASH_MIN_TICKS = 20;

  /** A book enchantment a bottle can carry. */
  enum Charm {
    PUNCH, FLAME, POWER, INFINITY, MULTISHOT;

    Id enchantment() {
      return Id.minecraft(name().toLowerCase());
    }

    static @Nullable Charm of(Id enchantment) {
      for (Charm charm : values()) {
        if (charm.enchantment().equals(enchantment)) {
          return charm;
        }
      }
      return null;
    }
  }

  public CharmedFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    List<String> names = new ArrayList<>();
    for (Charm charm : Charm.values()) {
      if (level >= fromLevel(charm)) {
        names.add(name(charm));
      }
    }
    statLore(v, String.join(", ", names), 1);
    statLore(v, Format.f(byLevel(getConfig().charmsPerBottleByLevel, level)), 2);
  }

  private int fromLevel(Charm charm) {
    return switch (charm) {
      case PUNCH, FLAME -> getConfig().punchAndFlameFromLevel;
      case POWER, INFINITY -> getConfig().powerAndInfinityFromLevel;
      case MULTISHOT -> getConfig().multishotFromLevel;
    };
  }

  private String name(Charm charm) {
    return Text.key(PairMessages.signatureKey(getSlot()) + ".charm_" + charm.name().toLowerCase()).resolve();
  }

  /** The charms written on {@code item}, in the order they were added. */
  static List<Charm> charms(@Nullable ItemRef item) {
    String text = item == null || item.isEmpty() ? null : item.data().get(CHARMS);
    List<Charm> charms = new ArrayList<>();
    if (text != null) {
      for (String part : text.split(",")) {
        for (Charm charm : Charm.values()) {
          if (charm.name().equalsIgnoreCase(part.trim()) && !charms.contains(charm)) {
            charms.add(charm);
          }
        }
      }
    }
    return charms;
  }

  /** True when the charm works on this kind of bottle on this platform: the cloud charms need cloud access. */
  private static boolean fits(Charm charm, boolean lingering) {
    return switch (charm) {
      case INFINITY -> lingering && CloudPort.current().available();
      case POWER, MULTISHOT -> !lingering || CloudPort.current().available();
      default -> true;
    };
  }

  /** The charms of {@code item} that act for a thrower at {@code level}. */
  private Set<Charm> usable(List<Charm> charms, int level, boolean lingering) {
    Set<Charm> usable = EnumSet.noneOf(Charm.class);
    int most = byLevel(getConfig().charmsPerBottleByLevel, level);
    for (Charm charm : charms) {
      if (usable.size() < most && level >= fromLevel(charm) && fits(charm, lingering)) {
        usable.add(charm);
      }
    }
    return usable;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareAnvilEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || e.inputs().size() < 2) {
      return;
    }
    ItemRef result = charm(player, e.inputs().get(0), e.inputs().get(1), level);
    if (result != null) {
      e.setResult(result);
      e.setRepairCost(byLevel(getConfig().anvilCostLevels, level));
    }
  }

  /** The potion charmed with the book's allowed enchantments, or null when the anvil refuses the pair. */
  @Nullable ItemRef charm(PlayerRef player, @Nullable ItemRef potion, @Nullable ItemRef book, int level) {
    if (potion == null || potion.isEmpty() || book == null || !BOOK.equals(book.type()) || potion.amount() != 1
        || (!SPLASH.equals(potion.type()) && !LINGERING.equals(potion.type())) || !Brews.brewedBy(potion, player)
        || MosaicFlask.isFlask(potion) || Brews.effects(potion).isEmpty()) {
      return null;
    }
    boolean lingering = LINGERING.equals(potion.type());
    List<Charm> charms = charms(potion);
    int most = byLevel(getConfig().charmsPerBottleByLevel, level);
    boolean added = false;
    for (Id enchantment : new TreeMap<>(book.storedEnchantments()).keySet()) {
      Charm charm = Charm.of(enchantment);
      if (charm != null && charms.size() < most && level >= fromLevel(charm) && fits(charm, lingering)
          && !charms.contains(charm)) {
        charms.add(charm);
        added = true;
      }
    }
    if (!added) {
      return null;
    }
    ItemRef charmed = potion.copyWithAmount(1);
    List<String> written = new ArrayList<>(charms.size());
    List<String> shown = new ArrayList<>(charms.size());
    for (Charm charm : charms) {
      written.add(charm.name().toLowerCase());
      shown.add(name(charm));
    }
    charmed.data().set(CHARMS, String.join(",", written));
    charmed.setGlintOverride(true);
    SwordBladeLore.replace(charmed, LORE, null, TextFormat.AQUA + Text.key(PairMessages.signatureKey(getSlot()) + ".mark")
        .with("charms", String.join(", ", shown)).resolve());
    return charmed;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    ItemRef item = charms(e.item()).isEmpty() ? e.potion().item() : e.item();
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), item);
    int level = thrower == null ? 0 : getActiveLevel(thrower);
    Set<Charm> charms = level > 0 ? usable(charms(item), level, false) : Set.of();
    if (!charms.isEmpty()) {
      fire(thrower, null, e.potion().location(), false, new Splash(e, charms));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(LingeringPotionSplashEvent e) {
    ItemRef item = charms(e.item()).isEmpty() ? e.potion().item() : e.item();
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), item);
    int level = thrower == null ? 0 : getActiveLevel(thrower);
    Set<Charm> charms = level > 0 ? usable(charms(item), level, true) : Set.of();
    if (!charms.isEmpty()) {
      fire(thrower, null, e.potion().location(), false, new Cloud(e, charms));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Splash splash = context(Splash.class);
    if (splash != null) {
      burst(use.player(), splash.event(), splash.charms());
      return Outcome.QUIET;
    }
    Cloud cloud = context(Cloud.class);
    if (cloud != null) {
      linger(use.player(), cloud.event(), cloud.charms());
      return Outcome.QUIET;
    }
    return Outcome.MISSED;
  }

  private void burst(PlayerRef thrower, PotionSplashEvent e, Set<Charm> charms) {
    Loc at = e.potion().location();
    Vec3 forward = heading(e.potion(), thrower);
    List<EffectInstance> effects = charms.contains(Charm.POWER) ? raised(e.effects()) : e.effects();
    Map<LivingRef, Loc> reached = new LinkedHashMap<>();
    if (charms.contains(Charm.MULTISHOT)) {
      e.setCancelled(true);
      List<Loc> points = fan(at, forward);
      double radius = getConfig().burstRadius;
      double reach = radius + getConfig().multishotSpacing;
      for (EntityRef entity : at.world().nearbyEntities(at.position(), reach, radius / 2D, reach)) {
        if (!(entity instanceof LivingRef target) || !target.isValid()) {
          continue;
        }
        Loc nearest = points.getFirst();
        for (Loc point : points) {
          if (point.distance(target.location()) < nearest.distance(target.location())) {
            nearest = point;
          }
        }
        double distance = nearest.distance(target.location());
        if (distance < radius) {
          dose(thrower, target, effects, (1D - distance / radius) * getConfig().multishotShare);
          reached.put(target, nearest);
        }
      }
    } else {
      for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
        if (hit.getValue() > 0D) {
          if (charms.contains(Charm.POWER)) {
            boost(thrower, hit.getKey(), e.effects(), effects, hit.getValue());
          }
          reached.put(hit.getKey(), at);
        }
      }
    }
    strike(thrower, reached, charms, forward);
    play(thrower, at, forward, charms, BrewFx.color(e.effects()), false);
  }

  private void linger(PlayerRef thrower, LingeringPotionSplashEvent e, Set<Charm> charms) {
    CloudPort port = CloudPort.current();
    EntityRef main = e.cloud();
    Loc at = e.potion().location();
    Vec3 forward = heading(e.potion(), thrower);
    double radius = port.radius(main) > 0D ? port.radius(main) : getConfig().cloudRadius;
    int life = port.durationTicks(main) > 0 ? port.durationTicks(main) : getConfig().cloudTicks;
    PotionContents contents = port.contents(main);
    List<EntityRef> clouds = new ArrayList<>();
    boolean multishot = charms.contains(Charm.MULTISHOT);
    int each = multishot ? (int) Math.round(life * getConfig().multishotShare) : life;
    if (charms.contains(Charm.POWER) || multishot) {
      PotionContents spread = charms.contains(Charm.POWER)
          ? contents.withCustomEffects(raised(Brews.effects(contents))) : contents;
      List<Loc> points = multishot ? fan(at, forward) : List.of(at);
      if (charms.contains(Charm.POWER)) {
        e.setCancelled(true);
      } else {
        port.setDurationTicks(main, each);
        clouds.add(main);
        points = points.subList(1, points.size());
      }
      for (Loc point : points) {
        EntityRef spawned = port.spawnCloud(point, spread, radius, each, thrower);
        if (spawned != null) {
          Brews.stampCloud(spawned, thrower.uuid());
          clouds.add(spawned);
        }
      }
    } else {
      clouds.add(main);
    }
    if (charms.contains(Charm.INFINITY)) {
      for (EntityRef cloud : clouds) {
        port.setRadiusPerTick(cloud, 0D);
        port.setDurationTicks(cloud, (int) Math.round(port.durationTicks(cloud) * getConfig().infinityLengthMultiplier));
      }
    }
    Map<LivingRef, Loc> reached = new LinkedHashMap<>();
    for (Loc point : multishot ? fan(at, forward) : List.of(at)) {
      for (EntityRef entity : point.world().nearbyEntities(point.position(), radius, radius / 2D, radius)) {
        if (entity instanceof LivingRef target && target.isValid() && point.distance(target.location()) < radius) {
          reached.putIfAbsent(target, point);
        }
      }
    }
    strike(thrower, reached, charms, forward);
    play(thrower, at, forward, charms, BrewFx.color(Brews.effects(contents)), true);
  }

  /** The impact and one burst point either side of the throw, {@code multishotSpacing} blocks out. */
  private List<Loc> fan(Loc at, Vec3 forward) {
    Vec3 right = new Vec3(-forward.z(), 0D, forward.x()).multiply(getConfig().multishotSpacing);
    return List.of(at, at.add(right), at.add(right.multiply(-1D)));
  }

  /** Each effect one level stronger up to the cap; Harming and other instant harm stay as brewed. */
  List<EffectInstance> raised(List<EffectInstance> effects) {
    List<EffectInstance> raised = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      boolean raise = !Brews.INSTANT_DAMAGE.equals(effect.type()) && effect.amplifier() < getConfig().powerCap
          && (Brews.INSTANT_HEALTH.equals(effect.type()) || !Brews.instant(effect.type()));
      raised.add(raise ? EffectInstance.of(effect.type(), effect.durationTicks(), effect.amplifier() + 1)
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()) : effect);
    }
    return raised;
  }

  /** What Power adds on top of the vanilla splash the target already takes at {@code share}. */
  private void boost(PlayerRef thrower, LivingRef target, List<EffectInstance> brewed, List<EffectInstance> raised,
                     double share) {
    boolean self = target.uuid().equals(thrower.uuid());
    for (int index = 0; index < raised.size(); index++) {
      EffectInstance up = raised.get(index);
      EffectInstance was = brewed.get(index);
      if (up.amplifier() <= was.amplifier() || (Brews.harmful(up.type()) && (self || !TargetRules.harmable(this, thrower, target)))) {
        continue;
      }
      if (Brews.INSTANT_HEALTH.equals(up.type())) {
        target.heal(4D * ((1 << Math.min(4, up.amplifier())) - (1 << Math.min(4, was.amplifier()))) * share);
      } else if (up.isInfinite()) {
        Brews.give(target, up);
      } else if (share * up.durationTicks() > SPLASH_MIN_TICKS) {
        Brews.give(target, Brews.withDuration(up, (int) Math.round(share * up.durationTicks())));
      }
    }
  }

  /** One Multishot burst on {@code target}: instant effects at {@code share} strength, lasting ones at that share of their length. */
  private void dose(PlayerRef thrower, LivingRef target, List<EffectInstance> effects, double share) {
    boolean self = target.uuid().equals(thrower.uuid());
    boolean mayHarm = !self && TargetRules.harmable(this, thrower, target);
    List<EffectInstance> given = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type()) && !mayHarm) {
        continue;
      }
      if (Brews.INSTANT_HEALTH.equals(effect.type())) {
        target.heal(4D * (1 << Math.min(4, effect.amplifier())) * share);
        given.add(effect);
      } else if (Brews.INSTANT_DAMAGE.equals(effect.type())) {
        target.damage(6D * (1 << Math.min(4, effect.amplifier())) * share, Id.minecraft("magic"), thrower);
        given.add(effect);
      } else if (effect.isInfinite()) {
        Brews.give(target, effect);
        given.add(effect);
      } else if (!Brews.instant(effect.type()) && share * effect.durationTicks() > SPLASH_MIN_TICKS) {
        EffectInstance scaled = Brews.withDuration(effect, (int) Math.round(share * effect.durationTicks()));
        Brews.give(target, scaled);
        given.add(scaled);
      }
    }
    if (!given.isEmpty() && !self) {
      BrewHits.record(thrower, target, given);
    }
  }

  /** Punch throws each creature out from the burst that reached it; Flame sets it alight. Never the thrower or an ally. */
  private void strike(PlayerRef thrower, Map<LivingRef, Loc> reached, Set<Charm> charms, Vec3 forward) {
    if (!charms.contains(Charm.PUNCH) && !charms.contains(Charm.FLAME)) {
      return;
    }
    for (Map.Entry<LivingRef, Loc> hit : reached.entrySet()) {
      LivingRef target = hit.getKey();
      if (target.uuid().equals(thrower.uuid()) || !TargetRules.harmable(this, thrower, target)) {
        continue;
      }
      if (charms.contains(Charm.PUNCH)) {
        Vec3 away = target.location().position().subtract(hit.getValue().position());
        Vec3 flat = new Vec3(away.x(), 0D, away.z());
        Vec3 push = flat.lengthSquared() < 1.0E-4D ? forward : flat.normalize();
        target.setVelocity(target.velocity().add(push.multiply(getConfig().punchStrength))
            .add(new Vec3(0D, getConfig().punchLift, 0D)));
      }
      if (charms.contains(Charm.FLAME)) {
        target.setFireTicks(getConfig().flameTicks);
      }
    }
  }

  /** Where the bottle was going when it broke, level; the thrower's facing when it fell straight down. */
  private static Vec3 heading(EntityRef potion, PlayerRef thrower) {
    Vec3 velocity = potion.velocity();
    Vec3 flat = new Vec3(velocity.x(), 0D, velocity.z());
    if (flat.lengthSquared() < 1.0E-4D) {
      Vec3 look = thrower.location().direction();
      flat = new Vec3(look.x(), 0D, look.z());
    }
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  private void play(PlayerRef thrower, Loc at, Vec3 forward, Set<Charm> charms, Rgb color,
                    boolean cloud) {
    boolean multishot = charms.contains(Charm.MULTISHOT);
    double spacing = getConfig().multishotSpacing;
    FxArgs args = FxArgs.builder().color("potion", color).vector("forward", forward).number("spacing", spacing)
        .flag("multishot", multishot).flag("punch", charms.contains(Charm.PUNCH)).flag("flame", charms.contains(Charm.FLAME))
        .flag("power", charms.contains(Charm.POWER)).flag("infinity", charms.contains(Charm.INFINITY)).flag("cloud", cloud)
        .build();
    Vec3 right = new Vec3(-forward.z(), 0D, forward.x()).multiply(spacing);
    cue(at, new FxCue(BrewingDeclarations.Cues.CHARMED_FLASK, args), FxPriority.COMBAT, FxKind.AESTHETIC, thrower,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.ENCHANT, getConfig().fallbackGlyphs, 0D, 0.3D, 0D, 0.6D, 0.6D);
          if (multishot) {
            fallback.particle(Particles.ENCHANT, getConfig().fallbackGlyphs, right.x(), 0.3D, right.z(), 0.6D, 0.6D)
                .particle(Particles.ENCHANT, getConfig().fallbackGlyphs, -right.x(), 0.3D, -right.z(), 0.6D, 0.6D);
          }
          if (charms.contains(Charm.FLAME)) {
            fallback.particle(Particles.FLAME, getConfig().fallbackGlyphs / 3, 0D, 0.3D, 0D, 0.8D, 0.02D);
          }
          fallback.sound(Id.minecraft("block.enchantment_table.use"), 0.7F, 1.1F);
        });
  }

  private record Splash(PotionSplashEvent event, Set<Charm> charms) {
  }

  private record Cloud(LingeringPotionSplashEvent event, Set<Charm> charms) {
  }

  @ConfigDescription("An enchanted book at the anvil charms a splash or lingering potion you brewed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Anvil levels one charm costs at levels 1, 2 and 3.", impact = "Higher values make charming dearer.")
    int[] anvilCostLevels = {5, 10, 15};
    @ConfigDoc(value = "Charms one bottle holds at levels 1, 2 and 3.", impact = "Higher values stack more charms on one bottle.")
    int[] charmsPerBottleByLevel = {1, 1, 2};
    @ConfigDoc(value = "Mutation level that unlocks Punch and Flame.", impact = "Lower values unlock them sooner.")
    int punchAndFlameFromLevel = 1;
    @ConfigDoc(value = "Mutation level that unlocks Power and Infinity.", impact = "Lower values unlock them sooner.")
    int powerAndInfinityFromLevel = 2;
    @ConfigDoc(value = "Mutation level that unlocks Multishot.", impact = "Lower values unlock it sooner.")
    int multishotFromLevel = 3;
    @ConfigDoc(value = "Share of strength and length each Multishot burst gives at its centre.", impact = "Higher values make each burst stronger.")
    double multishotShare = 0.7D;
    @ConfigDoc(value = "Blocks from the impact to each side burst of Multishot.", impact = "Higher values spread the fan wider.")
    double multishotSpacing = 3D;
    @ConfigDoc(value = "Reach of each Multishot burst in blocks; a vanilla splash reaches 4.", impact = "Higher values cover more per burst.")
    double burstRadius = 4D;
    @ConfigDoc(value = "Life multiplier an Infinity cloud gets; it also stops shrinking.", impact = "Higher values keep charmed clouds longer.")
    double infinityLengthMultiplier = 2D;
    @ConfigDoc(value = "Highest effect level index Power raises to; 2 is level III.", impact = "Higher values let Power climb further.")
    int powerCap = 2;
    @ConfigDoc(value = "Horizontal push Punch gives each creature.", impact = "Higher values throw creatures further.")
    double punchStrength = 1.2D;
    @ConfigDoc(value = "Upward push Punch gives each creature.", impact = "Higher values lift creatures higher.")
    double punchLift = 0.35D;
    @ConfigDoc(value = "Ticks Flame sets each creature alight.", impact = "Higher values burn longer.")
    int flameTicks = 80;
    @ConfigDoc(value = "Radius of a cloud the platform reports no size for.", impact = "Higher values reach further from a cloud.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Life in ticks of a cloud the platform reports no life for.", impact = "Higher values keep such clouds longer.")
    int cloudTicks = 600;
    @ConfigDoc(value = "Enchant glyph particles a plain client sees at each burst.", impact = "Higher values draw thicker bursts.")
    int fallbackGlyphs = 18;
  }
}
