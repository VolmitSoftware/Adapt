package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Kinetics, third ability: a servant raised while you fall drops to the ground ahead of you. Your
 * next falling strike within a few seconds lands part of its damage on the mobs around the servant too.
 */
public final class FallingServant extends ServantRaiseAbility<FallingServant.Config> {
  private final Map<UUID, Drop> drops = playerState();

  public FallingServant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected boolean ready(PlayerRef player) {
    return !player.isOnGround() && player.fallDistance() >= getConfig().minimumFall;
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    PlayerRef player = use.player();
    if (servant == null || !servant.isValid()) {
      return Outcome.MISSED;
    }
    Loc ground = ground(player);
    if (ground == null) {
      return Outcome.MISSED;
    }
    servant.teleport(ground, TeleportCause.PLUGIN);
    servant.setFallDistance(0F);
    drops.put(player.uuid(), new Drop(servant, System.currentTimeMillis() + getConfig().windowMillis,
        byLevel(getConfig().shareByLevel, use.level())));
    fx(ground.add(0, 0.2D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).burst(Particles.CLOUD, 10, 0.4D);
    return Outcome.lasting(servant, (int) (getConfig().windowMillis / 50L));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onSmash(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || player.fallDistance() < getConfig().minimumFall) {
      return;
    }
    Drop drop = drops.remove(player.uuid());
    if (drop == null || drop.until() < System.currentTimeMillis() || !drop.servant().isValid()) {
      return;
    }
    double damage = e.damage() * drop.share();
    double radius = getConfig().radius;
    int hit = 0;
    for (EntityRef entity : drop.servant().nearbyEntities(radius, radius, radius)) {
      if (hit >= getConfig().maxTargets) {
        break;
      }
      if (entity instanceof LivingRef living && living.has(EntityTrait.ENEMY) && !living.isDead()
          && canDamageTarget(player, living)) {
        hit++;
        AdaptApi.scheduler().runEntity(living, () -> {
          if (living.isValid() && !living.isDead()) {
            living.setNoDamageTicks(0);
            AbilityDamage.deal(living, damage, player);
          }
        });
      }
    }
    fx(drop.servant().location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .ring(Particles.CLOUD, radius * 0.7D, 14, 0.1D)
        .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 1F, 0.5F);
  }

  /** The ground a few blocks ahead of the player, below them. */
  private @Nullable Loc ground(PlayerRef player) {
    Loc at = player.location();
    double yaw = Math.toRadians(at.yaw());
    Loc ahead = at.add(-Math.sin(yaw) * getConfig().aheadBlocks, 0D, Math.cos(yaw) * getConfig().aheadBlocks);
    BlockRef column = player.world().blockAt(ahead);
    for (int down = 0; down <= getConfig().searchDepth; down++) {
      BlockRef feet = column.relative(0, -down, 0);
      if (feet.isPassable() && feet.relative(0, 1, 0).isPassable() && feet.relative(0, -1, 0).isSolid()) {
        return feet.location().add(0.5D, 0D, 0.5D);
      }
    }
    return null;
  }

  private record Drop(MobRef servant, long until, double share) {
  }

  @ConfigDescription("A servant raised mid-fall drops ahead of you and your next falling strike also lands around it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your falling strike dealt around the servant at levels 1, 2 and 3.", impact = "Higher values make the landing hit harder.")
    double[] shareByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Blocks fallen before a raise counts as mid-fall.", impact = "Higher values need a longer fall.")
    float minimumFall = 2F;
    @ConfigDoc(value = "Blocks ahead of you the servant lands.", impact = "Higher values drop it further in front.")
    double aheadBlocks = 3D;
    @ConfigDoc(value = "Blocks below you searched for ground.", impact = "Higher values find ground under higher falls.")
    int searchDepth = 32;
    @ConfigDoc(value = "Time after the raise in which your strike counts, in milliseconds.", impact = "Higher values give you longer to land.")
    long windowMillis = 5_000L;
    @ConfigDoc(value = "Blocks around the servant the landing reaches.", impact = "Higher values catch more mobs.")
    double radius = 3D;
    @ConfigDoc(value = "Most mobs the landing hits.", impact = "Lower values cap work in crowds.")
    int maxTargets = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
