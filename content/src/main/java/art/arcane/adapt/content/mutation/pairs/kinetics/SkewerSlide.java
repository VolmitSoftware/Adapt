package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilitySlipstreamSlide;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.WeaponStrike;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Agility, third ability: slide into a creature with a spear and you carry it ahead of you for the
 * rest of the slide, then drive it home with a full Charge Lance hit. A wall or another creature at the end stuns it.
 */
public final class SkewerSlide extends PairAbility<SkewerSlide.Config> {
  static final Id CUE = Id.adapt("kinetics/skewer_slide");
  static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id THUD = Id.minecraft("block.anvil.land");
  private static final Id PIERCE = Id.minecraft("item.trident.hit");
  private final Map<UUID, KineticsKit.Run> strides = playerState();
  private final Map<UUID, Slide> slides = playerState();
  private Subscription slide = Subscription.NONE;
  private Subscription slipstream = Subscription.NONE;

  public SkewerSlide(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("stone_spear"), Id.minecraft("trident")));
    requires(AgilitySlipstreamSlide.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    slide = AgilitySlipstreamSlide.onSlide(this::slid);
    slipstream = Slipstream.onSlide(this::slid);
  }

  @Override
  public void unregister() {
    slide.cancel();
    slipstream.cancel();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().carryBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().wallBonusByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().stunTicksByLevel, level) * 50L, 2), 3);
  }

  /** A slide starting with a spear in hand opens the window for one skewer, at the speed the player came in with. */
  void slid(PlayerRef p) {
    if (getActiveLevel(p) <= 0 || !ItemKinds.isSpear(p.inventory().mainHand()) || !readyToFire(p)) {
      return;
    }
    double entry = Math.max(KineticsKit.speed(strides, p), p.velocity().withY(0D).length());
    slides.put(p.uuid(), new Slide(entry, null, p.location(), false));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    KineticsKit.track(strides, e);
    Slide state = slides.get(p.uuid());
    if (state == null || e.to() == null) {
      return;
    }
    boolean going = sliding(p) && ItemKinds.isSpear(p.inventory().mainHand());
    if (state.target() == null) {
      LivingRef touched = going ? touched(p) : null;
      if (!going) {
        slides.remove(p.uuid());
      } else if (touched != null) {
        fire(p, touched, touched.location(), false, state);
      }
      return;
    }
    carry(p, state, e.to().position().subtract(e.from().position()).withY(0D), going);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    slides.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    slides.remove(e.player().uuid());
    strides.remove(e.player().uuid());
  }

  private boolean sliding(PlayerRef p) {
    AgilitySlipstreamSlide slide = PairAbility.owned(AgilitySlipstreamSlide.ID, AgilitySlipstreamSlide.class);
    Slipstream upgrade = PairAbility.owned(Slipstream.ID, Slipstream.class);
    return (slide != null && slide.sliding(p)) || (upgrade != null && upgrade.sliding(p));
  }

  /** The first creature whose box the sliding player's box reaches, else null. */
  private @Nullable LivingRef touched(PlayerRef p) {
    Box reach = p.boundingBox().expand(getConfig().contactReach);
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), getConfig().contactRadius, KineticsKit.MAX_CREATURES)) {
      if (foe.boundingBox().overlaps(reach)) {
        return foe;
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Slide state = context(Slide.class);
    if (state == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    if (target instanceof PlayerRef) {
      slides.remove(p.uuid());
      strike(p, target, state.entry(), use.level(), false);
      return Outcome.QUIET;
    }
    if (!TargetRules.movable(p, target) || TargetRules.isBoss(target)) {
      slides.remove(p.uuid());
      strike(p, target, state.entry(), use.level(), false);
      return Outcome.QUIET;
    }
    slides.put(p.uuid(), new Slide(state.entry(), target, target.location(), false));
    send(p, target.location(), Phase.SKEWER, null, p.location().direction().withY(0D));
    return Outcome.QUIET;
  }

  /** Moves the skewered creature with the player; ends on the carry length, a block, a border or the slide's end. */
  private void carry(PlayerRef p, Slide state, Vec3 moved, boolean going) {
    LivingRef target = state.target();
    if (target == null || !target.isValid() || target.isDead()) {
      slides.remove(p.uuid());
      return;
    }
    int level = Math.max(1, getActiveLevel(p));
    Loc at = target.location();
    double carried = at.position().subtract(state.from().position()).withY(0D).length();
    Vec3 heading = moved.lengthSquared() > 1.0E-6D ? moved.normalize() : p.location().direction().withY(0D).normalize();
    BlockRef wall = blockAhead(target, heading);
    boolean struck = state.struck() || driveThrough(p, target, heading);
    Loc next = at.add(moved.x(), 0D, moved.z());
    if (!going || carried >= byLevel(getConfig().carryBlocksByLevel, level) || wall != null
        || !allows(ProtectionCheck.REGION, p, next, target) || p.world().blockAt(next).isLiquid()) {
      slides.remove(p.uuid());
      boolean slammed = wall != null || struck;
      strike(p, target, state.entry(), level, slammed);
      send(p, at, slammed ? Phase.WALL : Phase.END, wall, heading);
      return;
    }
    if (struck != state.struck()) {
      slides.put(p.uuid(), new Slide(state.entry(), target, state.from(), true));
    }
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        target.setVelocity(new Vec3(moved.x(), Math.max(0D, target.velocity().y()), moved.z()));
      }
    });
  }

  /** The solid block the creature's leading face meets this tick, else null. */
  private @Nullable BlockRef blockAhead(LivingRef target, Vec3 heading) {
    Loc ahead = target.location().add(heading.x() * (target.width() * 0.5D + getConfig().wallReach), 0.1D,
        heading.z() * (target.width() * 0.5D + getConfig().wallReach));
    BlockRef feet = target.world().blockAt(ahead);
    if (feet.isSolid()) {
      return feet;
    }
    BlockRef body = feet.relative(0, 1, 0);
    return target.height() > 1D && body.isSolid() ? body : null;
  }

  /** Knocks aside every other creature the skewered one is driven into; true when it met one. */
  private boolean driveThrough(PlayerRef p, LivingRef target, Vec3 heading) {
    Box front = target.boundingBox().shift(heading.x() * getConfig().wallReach, 0D, heading.z() * getConfig().wallReach);
    boolean met = false;
    for (LivingRef other : KineticsKit.foes(this, p, target.location(), getConfig().contactRadius, KineticsKit.MAX_CREATURES)) {
      if (other.uuid().equals(target.uuid()) || !other.boundingBox().overlaps(front)) {
        continue;
      }
      met = true;
      Vec3 aside = new Vec3(-heading.z(), 0D, heading.x());
      Vec3 side = other.location().position().subtract(target.location().position()).dot(aside) < 0D ? aside.multiply(-1D) : aside;
      AdaptApi.scheduler().runEntity(other, () -> {
        if (other.isValid() && !other.isDead()) {
          AbilityDamage.deal(other, getConfig().throughDamage, p);
          other.setVelocity(other.velocity().add(side.multiply(getConfig().asideSpeed)).add(0D, 0.2D, 0D));
        }
      });
    }
    return met;
  }

  /** The end hit: a Charge Lance hit at the entry speed, plus the wall bonus and a stun when it was slammed. */
  private void strike(PlayerRef p, LivingRef target, double entry, int level, boolean slammed) {
    double share = 1D + KineticsChargeLance.chargeBonus(entry, getConfig().minSpeed, getConfig().speedFactor,
        getConfig().bonusCap);
    Vec3 push = target.location().position().subtract(p.location().position()).withY(0D);
    Vec3 knock = push.lengthSquared() > 1.0E-6D ? push.normalize().multiply(getConfig().endKnockback) : Vec3.ZERO;
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!WeaponStrike.strike(this, p, target, p.inventory().mainHand(), share, share, knock)) {
        return;
      }
      if (slammed && !(target instanceof PlayerRef)) {
        AbilityDamage.deal(target, byLevel(getConfig().wallBonusByLevel, level), p);
        int stun = byLevel(getConfig().stunTicksByLevel, level);
        target.addEffect(EffectInstance.of(SLOWNESS, stun, getConfig().stunAmplifier));
        Roots.daze(this, target, stun, p);
      }
    });
  }

  private void send(PlayerRef p, Loc at, Phase phase, @Nullable BlockRef wall, Vec3 heading) {
    Id block = wall == null ? KineticsKit.ground(p).type() : wall.type();
    cue(at, new FxCue(CUE, KineticsKit.args(this).integer("phase", phase.ordinal()).id("block", block)
            .vector("direction", heading).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.particle(Particles.CRIT, 6, 0D, 0.8D, 0D, 0.3D, 0.1D);
          if (phase == Phase.WALL && wall != null) {
            fx.particle(Particles.blockCrack(wall.state()), 10, 0D, 0.6D, 0D, 0.3D, 0.1D).sound(THUD, 0.5F, 0.8F);
          } else if (phase == Phase.SKEWER) {
            fx.sound(PIERCE, 0.7F, 1.0F);
          }
        });
  }

  /** Which moment of the skewer a cue shows. */
  enum Phase { SKEWER, END, WALL }

  /** One spear slide: the speed it began at, the creature it carries, where the carry began, and whether it struck one. */
  private record Slide(double entry, @Nullable LivingRef target, Loc from, boolean struck) {
  }

  @ConfigDescription("Slide into a creature with a spear to carry it ahead of you, then drive it home with a full charge hit; a wall at the end stuns it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a skewered creature is carried at levels 1, 2 and 3, in blocks.", impact = "Higher values carry it farther.")
    double[] carryBlocksByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Extra damage when the creature is driven into a wall or another creature at levels 1, 2 and 3.", impact = "Higher values reward pinning it.")
    double[] wallBonusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Stun after a wall or creature slam at levels 1, 2 and 3, in ticks.", impact = "Higher values hold it longer.")
    int[] stunTicksByLevel = {10, 15, 20};
    @ConfigDoc(value = "Slowness amplifier of the stun; 4 is Slowness V.", impact = "Higher values slow it harder.")
    int stunAmplifier = 4;
    @ConfigDoc(value = "Damage to each creature the skewered one is driven through.", impact = "Higher values hurt the pack more.")
    double throughDamage = 3D;
    @ConfigDoc(value = "Sideways speed given to creatures it is driven through, in blocks per tick.", impact = "Higher values clear the path wider.")
    double asideSpeed = 0.6D;
    @ConfigDoc(value = "Charge Lance's least speed for a bonus, in blocks per tick.", impact = "Higher values need a faster slide.")
    double minSpeed = 0.18D;
    @ConfigDoc(value = "Charge Lance bonus per block per tick of entry speed.", impact = "Higher values make faster slides hit harder.")
    double speedFactor = 2.0D;
    @ConfigDoc(value = "Most Charge Lance bonus, as a share of the spear's damage.", impact = "Higher values raise the end hit's ceiling.")
    double bonusCap = 1.25D;
    @ConfigDoc(value = "Knockback of the end hit, in blocks per tick.", impact = "Higher values throw the target farther.")
    double endKnockback = 0.4D;
    @ConfigDoc(value = "Gap between your box and a creature's that counts as touching, in blocks.", impact = "Higher values skewer from farther.")
    double contactReach = 1.5D;
    @ConfigDoc(value = "Search reach for creatures near the slide, in blocks.", impact = "Higher values look farther for contacts.")
    double contactRadius = 3.5D;
    @ConfigDoc(value = "How far ahead of the creature a wall or another creature counts as met, in blocks.", impact = "Higher values slam it sooner.")
    double wallReach = 0.35D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 6_000L, 6_000L};
    }
  }
}
