package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Excavation, third ability: a recovery jump off soft ground kicks a clod out of the block at whoever
 * hit you, and the clod blinds the attacker for a moment.
 */
public final class KickedDirt extends PairAbility<KickedDirt.Config> {
  private static final Id CUE = Id.adapt("agility/kicked_dirt");
  private static final Id CUE_BURST = Id.adapt("agility/kicked_dirt_burst");
  private static final int CLOD_FLIGHT_TICKS = 6;
  private static final double CLOD_GRAVITY = 0.04D;
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);
  private final Map<UUID, EntityRef> attackers = playerState();

  public KickedDirt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker && getActiveLevel(player) > 0) {
      attackers.put(player.uuid(), attacker);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0
        && ExcavationSoftFall.isSoftGround(player.world().blockAt(player.location()).relative(BlockFace.DOWN).type());
  }

  private void onKip(PlayerRef player) {
    EntityRef attacker = attackers.remove(player.uuid());
    if (attacker instanceof LivingRef living && living.isValid()
        && attacker.location().position().distanceSquared(player.location().position())
        <= getConfig().range * getConfig().range) {
      fire(player, living, living.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    target.addEffect(EffectInstance.of(BLINDNESS, (int) byLevel(getConfig().blindTicksByLevel, use.level()), 0));
    target.damage(getConfig().clodDamage, player);
    BlockStateRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN).state();
    Vec3 line = target.eyeLocation().position().subtract(player.location().position());
    Loc foot = player.location().add(0D, 0.3D, 0D);
    boolean thrown = false;
    if (ThrownPort.current().available() && line.lengthSquared() > 1.0E-4D) {
      Vec3 aim = target.eyeLocation().position().subtract(foot.position());
      Vec3 velocity = aim.multiply(1D / CLOD_FLIGHT_TICKS).add(0D, CLOD_GRAVITY * (CLOD_FLIGHT_TICKS + 1) / 2D, 0D);
      thrown = ThrownPort.current().throwBlock(player, ground, foot, velocity,
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).spin(30D).gravity(CLOD_GRAVITY).lifetimeTicks(CLOD_FLIGHT_TICKS * 2)
              .onHit((ThrownHit hit) -> cue(target.eyeLocation(), new FxCue(CUE_BURST, FxArgs.builder().id("ability", getId())
                  .id("block", ground.type()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> { }))
              .build()).isPresent();
    }
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).id("block", ground.type())
        .number("dx", line.x()).number("dy", line.y()).number("dz", line.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      Loc at = player.location().add(0D, 0.2D, 0D);
      Looks.tetherRig(this, at, at.add(line.x(), line.y(), line.z()), 8, Rgb.of(0x8A6A4A), FxKind.AESTHETIC, player);
      fx.particle(Particles.blockCrack(ground), 6, 0, 0.2D, 0, 0.2D, 0.05D).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 1.2F);
    });
    if (!thrown) {
      cue(target.eyeLocation(), new FxCue(CUE_BURST, FxArgs.builder().id("ability", getId()).id("block", ground.type()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.POOF, 4, 0.2D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A recovery jump off soft ground kicks a blinding clod at your attacker.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the attacker stays blind at levels 1, 2 and 3.", impact = "Higher values buy more time to escape.")
    long[] blindTicksByLevel = {20L, 30L, 40L};
    @ConfigDoc(value = "Damage the clod deals.", impact = "Higher values sting more.")
    double clodDamage = 1D;
    @ConfigDoc(value = "Farthest the attacker can be for the clod to reach, in blocks.", impact = "Higher values reach attackers further away.")
    double range = 10D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
