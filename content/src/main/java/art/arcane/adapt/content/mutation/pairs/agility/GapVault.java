package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Nether, second ability: Vault reads lava pools and fire lines as fences, so sprinting at one throws
 * a jump long and high enough to clear it.
 */
public final class GapVault extends PairAbility<GapVault.Config> {
  private static final Id CUE = Id.adapt("agility/gap_vault");
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id FIRE = Id.minecraft("fire");
  private static final Id SOUL_FIRE = Id.minecraft("soul_fire");
  private final Map<UUID, Long> vaultedAt = playerState();

  public GapVault(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
    requires(AgilityVault.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().gapBlocksByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting() || player.vehicle() != null || !player.isOnGround()
        || AgilityMoves.now() - vaultedAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().debounceTicks) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.level(AgilityMoves.vault(), player) <= 0 || gap(player, level) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int gap = gap(player, use.level());
    Vec3 look = player.location().direction().withY(0D);
    if (gap <= 0 || look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    look = look.normalize();
    double forward = getConfig().forwardBase + (gap * getConfig().forwardPerBlock);
    MotionPush.velocity(player, new Vec3(look.x() * forward, getConfig().liftBase + (gap * getConfig().liftPerBlock),
        look.z() * forward));
    vaultedAt.put(player.uuid(), AgilityMoves.now());
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", look.x() * gap).number("dz", look.z() * gap).integer("gap", gap).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.FLAME, 6, 0.3D)
        .sound(Sounds.ENTITY_RABBIT_JUMP, 0.8F, 0.8F));
    return Outcome.INSTANT;
  }

  /** The lava or fire blocks straight ahead, when the gap ends in solid ground within reach; else 0. */
  private int gap(PlayerRef player, int level) {
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return 0;
    }
    int dx = Math.abs(look.x()) >= Math.abs(look.z()) ? (int) Math.signum(look.x()) : 0;
    int dz = dx == 0 ? (int) Math.signum(look.z()) : 0;
    BlockRef feet = player.world().blockAt(player.location());
    int max = byLevel(getConfig().gapBlocksByLevel, level);
    int gap = 0;
    for (int step = 1; step <= max + 1; step++) {
      BlockRef ahead = feet.relative(dx * step, 0, dz * step);
      BlockRef floor = ahead.relative(BlockFace.DOWN);
      boolean hazard = FIRE.equals(ahead.type()) || SOUL_FIRE.equals(ahead.type()) || LAVA.equals(ahead.type())
          || LAVA.equals(floor.type());
      if (hazard) {
        gap++;
        continue;
      }
      return gap > 0 && gap <= max && floor.isSolid() && ahead.isPassable() ? gap : 0;
    }
    return 0;
  }

  @ConfigDescription("Sprinting at lava or fire throws a vault that clears it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest gap of lava or fire cleared at levels 1, 2 and 3, in blocks.", impact = "Higher values clear wider hazards.")
    int[] gapBlocksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Forward speed of the vault before the gap is added, in blocks per tick.", impact = "Higher values jump farther.")
    double forwardBase = 0.35D;
    @ConfigDoc(value = "Forward speed added per block of gap, in blocks per tick.", impact = "Higher values jump farther over wide gaps.")
    double forwardPerBlock = 0.12D;
    @ConfigDoc(value = "Upward speed of the vault before the gap is added, in blocks per tick.", impact = "Higher values jump higher.")
    double liftBase = 0.42D;
    @ConfigDoc(value = "Upward speed added per block of gap, in blocks per tick.", impact = "Higher values jump higher over wide gaps.")
    double liftPerBlock = 0.04D;
    @ConfigDoc(value = "Least ticks between two vaults.", impact = "Higher values stop repeated vaults.")
    long debounceTicks = 10L;
  }
}
