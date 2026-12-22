package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.golemancy.GolemLeap;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Axes leading Golemancy, first ability: a Worldsplitter impact calls your following and guardian golems, which leap in
 * an arc to land beside it and each slam the ground for their own damage, shredding everything they hit.
 */
public final class IronEchoSlam extends PairAbility<IronEchoSlam.Config> {
  private static final Id MODDED_HIT = Id.adapt("axes/pair/iron_echo_slam");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private final AxeSmash smasher = new AxeSmash(this, this::shred);

  public IronEchoSlam(MutationSlot slot) {
    super(slot, Config.class, IRON_BLOCK);
    requires(Worldsplitter.ID);
    AxesKit.onImpact(MODDED_HIT, this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0) + " blocks", 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) > 0) {
      fire(player, null, impact.at(), false, impact);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact impact = context(AxesKit.Impact.class);
    PlayerRef player = use.player();
    if (impact == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    int cap = byLevel(c.golemsByLevel, level);
    List<GolemHandle> crew = new ArrayList<>();
    for (GolemHandle golem : OwnedGolems.within(player, player.location(), byLevel(c.reachByLevel, level), AxesGolems::answers)) {
      if (crew.size() >= cap) {
        break;
      }
      crew.add(golem);
    }
    Loc spot = standing(impact.at(), c.scanUp, c.scanDown);
    List<Loc> landings = new ArrayList<>();
    List<GolemHandle> sent = new ArrayList<>();
    for (int i = 0; i < crew.size(); i++) {
      double angle = Math.PI * 2D * i / crew.size();
      Loc beside = standing(spot.add(Math.cos(angle) * c.landRing, 0D, Math.sin(angle) * c.landRing), c.scanUp, c.scanDown);
      Loc admitted = RiftBlink.admitPredicted(this, player, crew.get(i).entity().location(), beside);
      if (admitted != null) {
        sent.add(crew.get(i));
        landings.add(admitted);
      }
    }
    if (sent.isEmpty()) {
      return Outcome.MISSED;
    }
    for (int i = 0; i < sent.size(); i++) {
      GolemHandle golem = sent.get(i);
      Loc landing = landings.get(i);
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> spring(player, golem, landing, level));
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  private void spring(PlayerRef player, GolemHandle golem, Loc landing, int level) {
    MobRef body = golem.entity();
    if (body == null || !body.isValid() || body.isDead()) {
      return;
    }
    AccentPort.current().play(body, AccentPort.Accent.CROUCH);
    GolemLeap.leap(golem, landing, getConfig().leapApex, (GolemHandle landed) -> slam(player, landing, level));
  }

  /** The slam lands where the arc was aimed, so a golem knocked off its line still strikes beside the impact. */
  private void slam(PlayerRef player, Loc at, int level) {
    if (!player.isOnline()) {
      return;
    }
    Config c = getConfig();
    double radius = byLevel(c.radiusByLevel, level);
    double damage = byLevel(c.damageByLevel, level);
    smasher.smash(player, at, radius, damage, damage * c.edgeRatio, c.force, preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE),
        UnaryOperator.<ShockSpec>identity(), (LivingRef target) -> struck(player, target));
    AxesKit.cue(this, at, AxesDeclarations.CUE_GOLEM_SLAM, FxArgs.builder().number("radius", radius).build(), FxPriority.COMBAT, player,
        () -> fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .ring(Particles.blockCrack(AdaptApi.platform().host().items().blockState(IRON_BLOCK)), radius, 18, 0.1D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.8F, 0.8F)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.4F, 1.4F));
  }

  /** Whether a slam may strike {@code target}: other golems and the owner's own golems stand clear. */
  private static boolean struck(PlayerRef player, LivingRef target) {
    return !target.has(EntityTrait.GOLEM) && !OwnedGolems.ownedBy(target, player.uuid());
  }

  /** Every creature a slam hit takes the full Sunder shred of the owner's Sundering Cleave. */
  private void shred(PlayerRef player, List<LivingRef> hits) {
    int cap = AxesKit.sunderCap(player);
    for (LivingRef hit : hits) {
      if (hit.isValid() && !hit.isDead()) {
        AxesKit.addSunder(player, hit, cap);
      }
    }
  }

  /** The first standing spot at or below {@code near}: a solid block with two open blocks above it. */
  static Loc standing(Loc near, int up, int down) {
    WorldRef world = near.world();
    int x = near.blockX();
    int z = near.blockZ();
    int top = (int) Math.floor(near.y()) + up;
    for (int y = top; y >= top - up - down; y--) {
      if (world.blockAt(x, y, z).isSolid() && world.blockAt(x, y + 1, z).isPassable() && world.blockAt(x, y + 2, z).isPassable()) {
        return near.withPosition(new Vec3(near.x(), y + 1D, near.z()));
      }
    }
    return near;
  }

  @ConfigDescription("A thrown axe's impact calls your following and guardian golems to leap in and slam the ground beside it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most golems that answer a throw at levels 1, 2 and 3.", impact = "Higher values bring more golems into each slam.")
    int[] golemsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Blocks around you whose golems answer at levels 1, 2 and 3.", impact = "Higher values call golems from farther off.")
    double[] reachByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Radius of each golem's slam at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a crowd.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Damage each slam deals at its center at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Share of the center damage a slam deals at its edge.", impact = "Higher values keep the edge of the slam strong.")
    double edgeRatio = 0.4D;
    @ConfigDoc(value = "Knockback of a slam at its center.", impact = "Higher values throw creatures farther.")
    double force = 0.6D;
    @ConfigDoc(value = "Blocks from the impact each golem lands at.", impact = "Higher values spread the crew wider around the impact.")
    double landRing = 1.5D;
    @ConfigDoc(value = "Blocks above the higher end of the leap the arc peaks at.", impact = "Higher values make a taller, slower arc.")
    double leapApex = 3D;
    @ConfigDoc(value = "Blocks above the impact searched for ground to land on.", impact = "Higher values find ground over a ledge.")
    int scanUp = 2;
    @ConfigDoc(value = "Blocks below the impact searched for ground to land on.", impact = "Higher values find ground farther down.")
    int scanDown = 6;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
