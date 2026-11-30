package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Taming, third ability: a jump while riding your own mount leaps it with Skyrunner's high jump, so
 * horses, llamas and even pigs clear walls they never could.
 */
public final class LeapFrog extends PairAbility<LeapFrog.Config> {
  private final Map<UUID, Boolean> jumpHeld = playerState();

  public LeapFrog(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInputEvent e) {
    PlayerRef player = e.player();
    boolean jump = e.input().jump();
    Boolean was = jumpHeld.put(player.uuid(), jump);
    if (!jump || Boolean.TRUE.equals(was) || getActiveLevel(player) <= 0
        || AgilityMoves.level(AgilityMoves.skyrunner(), player) <= 0) {
      return;
    }
    EntityRef mount = mount(player);
    if (mount != null && mount.isOnGround()) {
      fire(player, mount, mount.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef mount = use.target();
    if (mount == null) {
      return Outcome.MISSED;
    }
    double height = getConfig().baseBlocks + byLevel(getConfig().extraBlocksByLevel, use.level());
    mount.setVelocity(mount.velocity().withY(AgilityHighJump.launchVelocity(height)));
    mount.setFallDistance(0F);
    fx(mount.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player())
        .burst(Particles.CLOUD, 10, 0.5D)
        .sound(Sounds.ENTITY_HORSE_BREATHE, 0.8F, 1.4F);
    return Outcome.INSTANT;
  }

  /** The rideable entity the player sits on, or null. */
  private static @Nullable EntityRef mount(PlayerRef player) {
    for (EntityRef nearby : player.nearbyEntities(2D, 3D, 2D)) {
      if (nearby.has(EntityTrait.VEHICLE) && nearby.passengers().stream()
          .anyMatch((EntityRef rider) -> rider.uuid().equals(player.uuid()))) {
        return nearby;
      }
    }
    return null;
  }

  @ConfigDescription("A jump while riding leaps your mount with Skyrunner's high jump.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to the mount's leap at levels 1, 2 and 3.", impact = "Higher values clear taller walls.")
    double[] extraBlocksByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Height of the leap before the level's extra blocks, in blocks.", impact = "Higher values leap higher at every level.")
    double baseBlocks = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
