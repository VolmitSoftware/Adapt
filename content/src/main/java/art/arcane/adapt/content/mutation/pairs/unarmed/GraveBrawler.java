package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.adaptation.excavation.ExcavationGraveDigger;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.DeathLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.excavation.Graves;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unarmed leading Excavation, third ability: a bare-hand kill on a grave mob can roll its loot again. Inside the
 * mutation Grave Digger is fused into Gravekeeper, which opens no graves, so earthen shovel digs open the ability's own.
 */
public final class GraveBrawler extends PairAbility<GraveBrawler.Config> {
  private static final FlyInSpec BURST = new FlyInSpec(1, 10, 1.4D, null);
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();
  private final DeathLoot loot = new DeathLoot();

  public GraveBrawler(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      ExcavationGraveDigger.raiseGrave(player, e.block().location());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public void unregister() {
    loot.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof LivingRef victim && CombatXp.isGraveMob(victim)) {
      loot.lethal(e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (!CombatXp.isGraveMob(e.entity())) {
      return;
    }
    List<ItemRef> copyable = loot.copyable(e);
    PlayerRef player = e.entity() instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && UnarmedKit.bareHanded(player) && getActiveLevel(player) > 0 && !copyable.isEmpty()) {
      fire(player, null, e.entity().location(), Mutations.farmed(player, e.entity()), new Copyable(e, copyable));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Copyable death = context(Copyable.class);
    if (death == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    EntityDeathEvent e = death.event();
    List<ItemRef> again = new ArrayList<>();
    for (ItemRef drop : death.drops()) {
      again.add(drop.copy());
    }
    burst(e, again);
    cue(e.entity().location(), FxCue.of(UnarmedDeclarations.cue("grave_spray")), FxPriority.TRANSITION, FxKind.AESTHETIC,
        use.player(), (FxEmitter fx) -> {
        });
    return Outcome.INSTANT;
  }

  /**
   * The second roll bursts out of the ground under the corpse as sprites and drops where each lands; where sprites are
   * not drawn it joins the normal drops.
   */
  static void burst(EntityDeathEvent e, List<ItemRef> again) {
    FlyInPort flyIn = FlyInPort.current();
    Loc corpse = e.entity().location();
    Loc under = corpse.add(0D, -0.6D, 0D);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    for (ItemRef drop : again) {
      Loc landing = corpse.add(random.nextGaussian() * 0.7D, 0.1D, random.nextGaussian() * 0.7D);
      if (flyIn.fly(drop, under, landing, BURST)) {
        AdaptApi.scheduler().runAt(landing, () -> landing.world().dropItem(landing.position(), drop), BURST.travelTicks());
      } else {
        e.drops().add(drop);
      }
    }
  }

  /** A grave mob's death and the drops it may roll again. */
  private record Copyable(EntityDeathEvent event, List<ItemRef> drops) {
  }

  @ConfigDescription("Earthen digs open graves; a bare-hand kill on a grave mob can roll its loot again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more grave mobs.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Chance of the second roll at levels 1, 2 and 3.", impact = "Higher values double the loot more often.")
    double[] chanceByLevel = {0.3D, 0.6D, 1D};
  }
}
