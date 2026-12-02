package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Swords leading Excavation, second ability: a sword kill on soft ground can leave a grave a shovel digs for treasure. */
public final class GravesideKill extends PairAbility<GravesideKill.Config> {
  private static final int MAX_GRAVES = 64;

  private final ExcavationLoot loot = new ExcavationLoot();
  private final Map<Grave, Long> graves = new ConcurrentHashMap<>();

  public GravesideKill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_sand"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().graveMillis, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    LivingRef victim = e.entity();
    BlockRef ground = victim.world().blockAt(victim.location()).relative(BlockFace.DOWN);
    if (!soft(ground.type())) {
      return;
    }
    fire(killer, null, ground.center(), Mutations.farmed(killer, victim), ground);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (graves.isEmpty()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef block = e.block();
    Long until = graves.remove(new Grave(player.uuid(), block.world().name(), block.pos()));
    if (until == null || until < System.currentTimeMillis() || !ItemKinds.isShovel(player.inventory().mainHand())) {
      return;
    }
    ExcavationLoot.Roll roll = loot.roll(ExcavationFinds.TREASURE_TABLE, ThreadLocalRandom.current());
    if (roll != null) {
      ExcavationFinds.unearthTreasure(this, player, block.center(), roll);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef ground = context(BlockRef.class);
    if (ground == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    graves.values().removeIf((Long until) -> until < now);
    if (graves.size() >= MAX_GRAVES) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    graves.put(new Grave(player.uuid(), ground.world().name(), ground.pos()), now + getConfig().graveMillis);
    Loc top = ground.center().add(0, 0.6D, 0);
    if (!FidelityKit.box("adapt:swords/grave", ground.pos().toString(), player, ground.location(), new Vec3(1D, 1D, 1D), Rgb.of(0x8A7452), (int) (getConfig().graveMillis / 50L))) {
      fx(top, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player)
          .particle(Particles.SOUL, 8, 0.3D, 0.1D, 0.3D, 0.02D, 0D)
          .particle(Particles.ASH, 12, 0.4D, 0.2D, 0.4D, 0.01D, 0D);
    }
    return Outcome.INSTANT;
  }

  static boolean soft(Id type) {
    return ExcavationFinds.isGraveSoil(type) || ExcavationFinds.isTreasureBlock(type);
  }

  private record Grave(UUID player, String world, BlockPos pos) {
  }

  @ConfigDescription("A sword kill on soft ground can open a grave that a shovel digs for a treasure roll.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a sword kill on soft ground opens a grave, at levels 1, 2 and 3.", impact = "Higher values open more graves.")
    double[] chanceByLevel = {0.20D, 0.35D, 0.50D};
    @ConfigDoc(value = "How long a grave stays open for your shovel, in milliseconds.", impact = "Higher values give more time to dig.")
    long graveMillis = 30_000L;
  }
}
