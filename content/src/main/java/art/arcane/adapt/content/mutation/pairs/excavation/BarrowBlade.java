package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Swords, first ability: graves you dig open release their dead, and a sword kill on one can turn
 * up a Treasure Hunter find and sharpens that sword for a while, as a Whetstone Ritual does, without a grindstone.
 */
public final class BarrowBlade extends PairAbility<BarrowBlade.Config> {
  private final ExcavationLoot loot = new ExcavationLoot();
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();
  private final Map<UUID, Edge> edges = new ConcurrentHashMap<>();

  private record Edge(double bonus, long until) {
  }

  private record Kill(Loc at, boolean sharpen) {
  }

  public BarrowBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().rollChanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().sharpByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().sharpMillisByLevel, level), 0), 3);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      HudStatus.cooldown(player, this, getConfig().graveCooldownMillis);
      Graves.raise(this, player, e.block().location(), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || !killer.uuid().equals(Graves.digger(e.entity()))
        || !ItemKinds.isSword(killer.inventory().mainHand()) || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, e.entity(), e.entity().location(), Mutations.farmed(killer, e.entity()),
        new Kill(e.entity().location(), true));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef owner = Marks.meleeAttacker(e);
    if (owner == null || !ItemKinds.isSword(owner.inventory().mainHand())) {
      return;
    }
    Edge edge = edges.get(owner.uuid());
    if (edge != null && edge.until() >= System.currentTimeMillis()) {
      e.setDamage(e.damage() + edge.bonus());
    } else {
      SwordCoats.dull(owner);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    edges.remove(e.player().uuid());
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    if (kill == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long lasts = byLevel(getConfig().sharpMillisByLevel, use.level());
    edges.put(player.uuid(), new Edge(byLevel(getConfig().sharpByLevel, use.level()),
        System.currentTimeMillis() + lasts));
    if (SwordCoats.whet(player, System.currentTimeMillis() + lasts)) {
      AdaptApi.scheduler().runEntity(player, () -> SwordCoats.dull(player), lasts / 50L + 1L);
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() < byLevel(getConfig().rollChanceByLevel, use.level())) {
      ExcavationLoot.Roll roll = loot.roll(getConfig().lootTable, random);
      if (roll != null) {
        ExcavationFinds.unearthTreasure(this, player, kill.at(), roll);
      }
    }
    fx(player.eyeLocation(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.5F, 1.4F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Graves you dig can release mobs whose sword kills turn up treasure and sharpen the sword.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more grave mobs.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Chance a sword kill on a grave mob turns up a find at levels 1, 2 and 3.", impact = "Higher values pay out more often.")
    double[] rollChanceByLevel = {0.45D, 0.75D, 1D};
    @ConfigDoc(value = "Damage the sharpened sword adds per hit at levels 1, 2 and 3.", impact = "Higher values make the edge stronger.")
    double[] sharpByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Milliseconds the edge lasts at levels 1, 2 and 3.", impact = "Higher values keep the sword sharp longer.")
    long[] sharpMillisByLevel = {60_000L, 90_000L, 120_000L};
    @ConfigDoc(value = "Weighted finds formatted as MATERIAL:weight:min:max.", impact = "Changes what a grave kill can turn up.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.TREASURE_TABLE);
  }
}
