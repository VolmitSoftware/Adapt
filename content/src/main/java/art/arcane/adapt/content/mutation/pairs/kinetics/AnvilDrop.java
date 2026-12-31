package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Kinetics leading Crafting, second ability: sneak and right-click with a mace at a creature or block in sight to drop
 * one of your anvils on that spot from above. It falls straight down for vanilla falling-anvil damage, crushes the
 * ground under it, and never becomes a block; the anvil in your pack comes back one wear stage worse, and the third
 * drop breaks it.
 */
public final class AnvilDrop extends PairAbility<AnvilDrop.Config> {
  static final Id CUE = Id.adapt("kinetics/anvil_drop");
  private static final Id ANVIL = Id.minecraft("anvil");
  private static final Id CHIPPED = Id.minecraft("chipped_anvil");
  private static final Id DAMAGED = Id.minecraft("damaged_anvil");
  private static final Id FALLING_ANVIL = Id.minecraft("falling_anvil");
  /** Worst first, so a worn anvil is spent before a whole one. */
  private static final List<Id> WORN_FIRST = List.of(DAMAGED, CHIPPED, ANVIL);
  private static final Rgb SHADOW = new Rgb(30, 24, 44);
  private static final double ANVIL_HEIGHT = 1D;
  private static final double RIG_REACH = 48D;
  private static final int SETTLE_TICKS = 10;
  private static final Vec3 BASE = new Vec3(0.5D, 0D, 0.5D);

  public AnvilDrop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (!e.action().isRightClick() || e.hand() != Hand.MAIN_HAND || !p.isSneaking()
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    fire(p, null, p.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    int level = use.level();
    Config c = getConfig();
    Loc impact = aim(p, byLevel(c.rangeByLevel, level));
    if (impact == null || !allows(ProtectionCheck.BLOCK_PLACE, p, impact, null)) {
      return Outcome.MISSED;
    }
    double fall = Math.min(byLevel(c.heightByLevel, level), clearAbove(impact, byLevel(c.heightByLevel, level)));
    if (fall < c.minFallBlocks) {
      return Outcome.MISSED;
    }
    Id worn = takeAnvil(p);
    if (worn == null) {
      return Outcome.MISSED;
    }
    wear(p, worn);
    int ticks = fallTicks(fall);
    double damage = Math.min(c.damageCap, c.damagePerBlock * fall);
    sky(p, impact, fall, ticks);
    AdaptApi.scheduler().runAt(impact, () -> land(p, impact, damage, ticks), ticks);
    HudStatus.cooldown(p, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  /** The spot in sight: the creature or block the player's look reaches within {@code range}, null when nothing is. */
  private @Nullable Loc aim(PlayerRef p, double range) {
    Loc eye = p.eyeLocation();
    Predicate<EntityRef> creatures = (EntityRef entity) -> entity instanceof LivingRef living
        && !living.uuid().equals(p.uuid()) && living.isValid() && !living.isDead();
    RayHit hit = p.world().rayTrace(eye.position(), eye.direction(), range, false, getConfig().aimWidth, creatures);
    if (hit == null) {
      return null;
    }
    if (hit.entity() != null) {
      return hit.entity().location();
    }
    BlockRef block = hit.block();
    return block == null ? null : Loc.of(p.world(), new Vec3(hit.position().x(), block.y() + 1D, hit.position().z()));
  }

  /** Blocks of open air straight up from {@code at}, short of {@code wanted} when a roof is in the way. */
  private static double clearAbove(Loc at, double wanted) {
    BlockHit roof = at.world().rayTraceBlockHit(at.position().add(0D, 0.1D, 0D), Vec3.UP, wanted + ANVIL_HEIGHT, false);
    return roof == null ? wanted : roof.position().y() - at.y() - ANVIL_HEIGHT;
  }

  /** Ticks an anvil takes to fall {@code blocks} under the configured gravity and drag. */
  int fallTicks(double blocks) {
    double speed = 0D;
    double dropped = 0D;
    int ticks = 0;
    while (dropped < blocks && ticks < getConfig().maxFallTicks) {
      speed = (speed + getConfig().gravity) * (1D - getConfig().drag);
      dropped += speed;
      ticks++;
    }
    return Math.max(1, ticks);
  }

  /** Takes the most worn anvil the player carries, a pack included, and reports which kind it was. */
  private static @Nullable Id takeAnvil(PlayerRef p) {
    for (Id kind : WORN_FIRST) {
      if (CarriedSupply.take(p, (ItemRef item) -> kind.equals(item.type()), 1) == 1) {
        return kind;
      }
    }
    return null;
  }

  /** The anvil the player gets back before the drop starts: one stage worse, or nothing for a damaged one. */
  private static void wear(PlayerRef p, Id worn) {
    Id next = ANVIL.equals(worn) ? CHIPPED : CHIPPED.equals(worn) ? DAMAGED : null;
    if (next == null) {
      return;
    }
    ItemRef back = AdaptApi.platform().host().items().create(next, 1);
    for (ItemRef left : p.inventory().addItem(back)) {
      p.world().dropItemNaturally(p.location().position(), left);
    }
  }

  /** The shadow and whistle at the spot, and the anvil itself falling into it. */
  private void sky(PlayerRef p, Loc impact, double fall, int ticks) {
    Config c = getConfig();
    Loc top = impact.add(0D, fall, 0D);
    cue(impact, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).integer("ticks", ticks)
            .number("radius", c.shockRadius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.ring(Particles.dust(SHADOW, 1.0F), c.shadowRadius, 16, 0.05D)
            .particle(Particles.dust(SHADOW, 1.0F), 4, 0D, 0.05D, 0D, c.shadowRadius * 0.5D, 0D)
            .sound(Sounds.BLOCK_ANVIL_PLACE, 0.5F, 1.0F)
            .sound(Id.minecraft("entity.firework_rocket.launch"), 0.4F, 1.7F));
    BlockStateRef state = AdaptApi.platform().host().items().blockState(ANVIL);
    if (ThrownPort.current().available()) {
      Optional<Thrown> flight = ThrownPort.current().throwBlock(p, state, top, Vec3.ZERO,
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).spin(0D).gravity(c.gravity).drag(c.drag)
              .lifetimeTicks(ticks + 2).build());
      flight.ifPresent((Thrown thrown) -> AdaptApi.scheduler().runAt(impact, thrown::remove, ticks));
      return;
    }
    DisplayRig rig = DisplayRig.open(this, impact, RIG_REACH, ticks + SETTLE_TICKS, FxKind.AESTHETIC, p,
        (PlayerRef viewer) -> true);
    if (rig == null) {
      return;
    }
    BlockDisplayRef anvil = rig.block(ANVIL, DisplayRig.pinned(new Vec3(-0.5D, fall, -0.5D), Quat.IDENTITY,
        new Vec3(1D, 1D, 1D), BASE), null);
    rig.reveal();
    // The client must tick once with the high pose, or the anvil shows on the ground at once.
    rig.later(2, () -> {
      if (anvil != null) {
        rig.pose(anvil, DisplayRig.pinned(new Vec3(-0.5D, 0D, -0.5D), Quat.IDENTITY, new Vec3(1D, 1D, 1D), BASE),
            Math.max(1, ticks - 2));
      }
    });
    rig.later(ticks, rig::close);
  }

  /** The anvil arrives: the creature under it takes the whole fall, the ground around it half. */
  private void land(PlayerRef p, Loc impact, double damage, int ticks) {
    Config c = getConfig();
    if (!p.isOnline()) {
      return;
    }
    for (LivingRef foe : KineticsKit.foes(this, p, impact, c.shockRadius, KineticsKit.MAX_CREATURES)) {
      if (TargetRules.harmable(this, p, foe)) {
        AbilityDamage.dealAs(foe, under(foe, impact) ? damage : damage * c.splashShare, FALLING_ANVIL, p);
      }
    }
    Id ground = impact.world().blockAt(impact.add(0D, -0.5D, 0D)).type();
    cue(impact, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).integer("ticks", SETTLE_TICKS)
            .number("radius", c.shockRadius).id("block", ground).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.burst(Particles.CLOUD, 8, 0.4D)
            .ring(Particles.dust(SkillMaterial.CRAFTING_COLD_IRON, 1.0F), c.shockRadius * 0.6D, 14, 0.1D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.9F, 1.0F));
    if (ShockPort.current().available()) {
      ShockPort.current().shock(impact, new ShockSpec(c.shockRadius, 0.6D, 6, p));
    }
    PackScene ring = PackScene.open(this, impact.add(0D, 0.05D, 0D), 48D, SETTLE_TICKS + 4, FxKind.AESTHETIC, p, 0.3D);
    if (ring != null) {
      double size = c.shockRadius * 2D / 3D;
      ring.part(PackLook.SHOCK_RING, SkillMaterial.CRAFTING_COLD_IRON, Vec3.ZERO, new Vec3(size, size, size),
          Quat.axisAngle(1F, 0F, 0F, (float) (-Math.PI / 2D)), 0D);
      ring.show();
      ring.later(5, () -> ring.end(5, 1D));
    }
  }

  /** Whether the creature stands in the anvil's own column. */
  private boolean under(LivingRef foe, Loc impact) {
    double reach = 0.5D + foe.width() * 0.5D;
    Vec3 offset = foe.location().position().subtract(impact.position());
    return Math.abs(offset.x()) <= reach && Math.abs(offset.z()) <= reach;
  }

  @ConfigDescription("Sneak and right-click with a mace at a creature or block in sight to drop one of your anvils on it from above. The anvil comes back one wear stage worse.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far away the target spot can be at levels 1, 2 and 3, in blocks.", impact = "Higher values let you drop anvils from farther.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "How high above the spot the anvil starts at levels 1, 2 and 3, in blocks.", impact = "Higher values hit harder: damage grows with the fall.")
    double[] heightByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Damage for each block the anvil falls, the vanilla falling anvil value.", impact = "Higher values make every drop hit harder.")
    double damagePerBlock = 2D;
    @ConfigDoc(value = "Most damage one anvil does, the vanilla falling anvil cap.", impact = "Higher values lift the cap on tall drops.")
    double damageCap = 40D;
    @ConfigDoc(value = "Share of the damage creatures near the landing take.", impact = "Higher values make the splash hit harder.")
    double splashShare = 0.5D;
    @ConfigDoc(value = "Blocks around the landing that take the splash.", impact = "Higher values reach more creatures.")
    double shockRadius = 2.5D;
    @ConfigDoc(value = "Least open air above the spot the anvil needs, in blocks.", impact = "Higher values refuse drops under low roofs.")
    double minFallBlocks = 3D;
    @ConfigDoc(value = "How wide the aim ray is when it looks for a creature, in blocks.", impact = "Higher values make small targets easier to pick.")
    double aimWidth = 0.4D;
    @ConfigDoc(value = "Blocks per tick squared the anvil speeds up by while falling.", impact = "Higher values shorten the warning before it lands.")
    double gravity = 0.08D;
    @ConfigDoc(value = "Share of its speed the anvil loses each tick.", impact = "Higher values slow the fall.")
    double drag = 0.02D;
    @ConfigDoc(value = "Most ticks a fall may take.", impact = "A safety bound on how long an anvil can be in the air.")
    int maxFallTicks = 60;
    @ConfigDoc(value = "Radius of the dark circle shown on the ground, in blocks.", impact = "Higher values show a wider warning.")
    double shadowRadius = 0.9D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
