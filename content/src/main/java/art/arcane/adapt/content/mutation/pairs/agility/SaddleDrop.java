package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.mob.AccentPort;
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
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Agility leading Taming, first ability: falling onto your own mount drops you straight into the saddle with no fall
 * damage, and the mount takes off with a short burst of Speed.
 */
public final class SaddleDrop extends PairAbility<SaddleDrop.Config> {
  private static final Id CUE_SADDLE = Id.adapt("agility/saddle_drop");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Set<Id> UNOWNED_MOUNTS = Set.of(Id.minecraft("pig"), Id.minecraft("strider"));

  public SaddleDrop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedAmplifierByLevel, level) + 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().speedTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround() || player.vehicle() != null || player.fallDistance() < getConfig().minFallBlocks
        || player.velocity().y() >= 0D || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef mount = mountBelow(player);
    if (mount != null) {
      fire(player, mount, mount.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef mount)) {
      return Outcome.MISSED;
    }
    MotionPort motion = MotionLedger.port();
    if (!(motion.available() ? motion.mount(player, mount) : mount.addPassenger(player))) {
      return Outcome.MISSED;
    }
    player.setFallDistance(0F);
    mount.setFallDistance(0F);
    int ticks = (int) byLevel(getConfig().speedTicksByLevel, use.level());
    mount.addEffect(EffectInstance.of(SPEED, ticks, byLevel(getConfig().speedAmplifierByLevel, use.level())));
    AccentPort.current().play(mount, AccentPort.Accent.REAR);
    cue(mount.location(), AgilityMoves.cue(CUE_SADDLE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 8, 0.4D)
        .chord(Sounds.ENTITY_HORSE_SADDLE, 0.8F, 1F, Sounds.ENTITY_HORSE_GALLOP, 0.6F, 1.2F));
    return Outcome.lasting(mount, ticks);
  }

  /** A rideable mount of the player's just below their feet, or null. */
  private @Nullable LivingRef mountBelow(PlayerRef player) {
    double reach = getConfig().catchBlocks;
    for (EntityRef nearby : player.nearbyEntities(1D, reach + 3D, 1D)) {
      if (!(nearby instanceof LivingRef living) || nearby instanceof PlayerRef || !nearby.has(EntityTrait.VEHICLE)
          || !nearby.passengers().isEmpty()) {
        continue;
      }
      double above = player.location().y() - (nearby.location().y() + nearby.height());
      boolean owned = player.uuid().equals(nearby.tameOwner()) || UNOWNED_MOUNTS.contains(nearby.type());
      if (owned && above >= -0.5D && above <= reach) {
        return living;
      }
    }
    return null;
  }

  @ConfigDescription("Falling onto your own mount lands you in the saddle, and the mount takes off with Speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed amplifier given to the mount at levels 1, 2 and 3, 0 for Speed I.", impact = "Higher values launch the mount faster.")
    int[] speedAmplifierByLevel = {0, 1, 1};
    @ConfigDoc(value = "Ticks of Speed given to the mount at levels 1, 2 and 3.", impact = "Higher values keep the burst longer.")
    long[] speedTicksByLevel = {60L, 80L, 100L};
    @ConfigDoc(value = "Least fall, in blocks, that drops you into the saddle.", impact = "Higher values need a longer drop.")
    double minFallBlocks = 2D;
    @ConfigDoc(value = "Highest above the mount's back you can be and still be caught, in blocks.", impact = "Higher values catch you from further up.")
    double catchBlocks = 1.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
