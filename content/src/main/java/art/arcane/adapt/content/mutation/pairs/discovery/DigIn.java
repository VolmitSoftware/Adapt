package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Discovery leading Excavation, third ability: each natural soft block you dig with a shovel while something hunts you
 * adds a point of armor on top of World Armor, up to a cap; the layer holds while you keep digging and falls away after.
 * While it is up, World Armor also counts the soft ground around you as stone.
 */
public final class DigIn extends WorldArmorBonus<DigIn.Config> {
  static final Id CUE = Id.adapt("discovery/dig_in");
  private static final Id STONE = Id.minecraft("stone");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("dirt"), Id.minecraft("coarse_dirt"),
      Id.minecraft("rooted_dirt"), Id.minecraft("grass_block"), Id.minecraft("podzol"), Id.minecraft("mycelium"),
      Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"), Id.minecraft("clay"), Id.minecraft("mud"),
      Id.minecraft("snow_block"), Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));

  private final Map<UUID, Layer> layers = playerState();

  public DigIn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + cap(level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef block = e.block();
    int level = getActiveLevel(player);
    if (level <= 0 || !usable() || !ItemKinds.isShovel(player.inventory().mainHand()) || !Unearth.natural(block)
        || !hunted(player)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Layer layer = layers.computeIfAbsent(player.uuid(), (UUID ignored) -> new Layer());
    int before = layer.points(now, getConfig());
    layer.set(Math.min(cap(level), before + 1), now);
    if (layer.base > before) {
      addStat(player, "discovery.excavation.dig-in.points", 1);
      Loc chest = player.location().add(0D, FxAnchors.SHIELD_HEIGHT, 0D);
      cue(chest, new FxCue(CUE, FxArgs.builder().id("block", block.type()).vector("from", block.center().position()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.blockCrack(block.state()), 6, 0D, 0D, 0D, 0.25D, 0D)
              .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.5F, 0.9F));
    }
    update(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onQuit(PlayerQuitEvent e) {
    layers.remove(e.player().uuid());
  }

  /** A hostile mob, a mob that targets you, or a player who hit you lately within the threat radius. */
  boolean hunted(PlayerRef player) {
    double radius = getConfig().threatRadius;
    double square = radius * radius;
    Loc at = player.location();
    for (EntityRef entity : player.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (!(entity instanceof MobRef mob) || !mob.isValid() || mob.isDead() || mob.location().distanceSquared(at) > square) {
        continue;
      }
      boolean targets = mob.target() != null && player.uuid().equals(mob.target().uuid());
      if (targets || mob.has(EntityTrait.MONSTER) || mob.has(EntityTrait.ENEMY)) {
        return true;
      }
    }
    for (PlayerRef attacker : CombatTag.recentAttackers(player, getConfig().attackerWindowMillis)) {
      if (attacker.world().uid().equals(player.world().uid()) && attacker.location().distanceSquared(at) <= square) {
        return true;
      }
    }
    return false;
  }

  /** The layer's armor now, after any decay. */
  int points(PlayerRef player) {
    Layer layer = layers.get(player.uuid());
    if (layer == null) {
      return 0;
    }
    int points = layer.points(AdaptApi.clock().millis(), getConfig());
    if (points <= 0) {
      layers.remove(player.uuid(), layer);
    }
    return points;
  }

  @Override
  protected void risingCue(PlayerRef player, boolean first) {
  }

  @Override
  protected double bonus(PlayerRef player, int level) {
    int points = Math.min(cap(level), points(player));
    if (points <= 0) {
      return 0D;
    }
    DiscoveryArmor armor = PairAbility.owned(DiscoveryArmor.ID, DiscoveryArmor.class);
    int armorLevel = armor == null ? 0 : armor.getActiveLevel(player);
    double stone = points(STONE);
    return points + extra(player.location(), getConfig().radius, armorLevel,
        (Id type) -> SOFT.contains(type) ? Math.max(0D, stone - points(type)) : 0D);
  }

  int cap(int level) {
    return Math.max(0, byLevel(getConfig().capByLevel, level));
  }

  static final class Layer {
    int base;
    long lastDig;

    synchronized int points(long now, Config config) {
      long idle = now - lastDig - Math.max(0L, config.holdMillis);
      if (idle < 0L) {
        return base;
      }
      long lost = idle / Math.max(1L, config.decayMillis);
      return (int) Math.max(0L, base - lost);
    }

    synchronized void set(int points, long now) {
      base = points;
      lastDig = now;
    }
  }

  @ConfigDescription("Digging natural soft ground with a shovel while something hunts you builds armor that fades once you stop digging.")
  public static class Config extends WorldArmorBonus.Config {
    @ConfigDoc(value = "Most armor the layer reaches at levels 1, 2 and 3.", impact = "Higher values let digging armor you more.")
    int[] capByLevel = {4, 6, 8};
    @ConfigDoc(value = "How long the layer holds after your last dig, in milliseconds.", impact = "Higher values keep the armor longer between digs.")
    long holdMillis = 6000L;
    @ConfigDoc(value = "Milliseconds per point the layer loses once the hold runs out.", impact = "Higher values make the armor fade slower.")
    long decayMillis = 2000L;
    @ConfigDoc(value = "How near a hostile mob or a recent attacker must be for a dig to count, in blocks.", impact = "Higher values count threats farther away.")
    double threatRadius = 16D;
    @ConfigDoc(value = "How recently a player must have hit you to count as a threat, in milliseconds.", impact = "Higher values keep attackers counted longer.")
    long attackerWindowMillis = 10_000L;

    public Config() {
      updateMillis = 1000L;
      maxBonus = 14D;
    }
  }
}
