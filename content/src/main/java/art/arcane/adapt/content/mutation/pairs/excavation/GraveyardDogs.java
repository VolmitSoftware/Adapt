package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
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
 * Excavation leading Taming, second ability: a grave you dig open sends your pets onto its zombie or skeleton at once,
 * and a kill they make there pays Grave Digger's bone loot as if you had made it.
 */
public final class GraveyardDogs extends PairAbility<GraveyardDogs.Config> {
  /** How long a sent pet kicks up its trail. */
  private static final long TRAIL_TICKS = 400L;
  private final ExcavationLoot loot = new ExcavationLoot();
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();

  private record Grave(LivingRef mob) {
  }

  private record PetKill(Loc at) {
  }

  public GraveyardDogs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rotten_flesh"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().petsByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) > now) {
      return;
    }
    graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
    HudStatus.cooldown(player, this, getConfig().graveCooldownMillis);
    EntityRef grave = Graves.raise(this, player, e.block().location(), true);
    if (grave instanceof LivingRef living) {
      fire(player, living, living.location(), false, new Grave(living));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    UUID digger = Graves.digger(e.entity());
    EntityRef by = e.directDamager();
    if (digger == null || !(by instanceof MobRef pet) || !digger.equals(pet.tameOwner())) {
      return;
    }
    for (PlayerRef player : e.entity().world().players()) {
      if (player.uuid().equals(digger) && getActiveLevel(player) > 0) {
        fire(player, e.entity(), e.entity().location(), Mutations.farmed(player, e.entity()),
            new PetKill(e.entity().location()));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public Outcome run(BlockUse use) {
    Grave grave = context(Grave.class);
    if (grave != null) {
      int sent = 0;
      for (MobRef pet : Pets.near(use.player(), getConfig().petRadius, byLevel(getConfig().petsByLevel, use.level()))) {
        pet.setTarget(grave.mob());
        FxAttach trail = Fx.attach(this, pet, FxCue.of(ExcavationFidelity.cueId("bone_trail")), FxKind.AESTHETIC, use.player());
        if (trail.active() && !AdaptApi.scheduler().runEntity(pet, trail::end, TRAIL_TICKS, trail::end)) {
          trail.end();
        }
        sent++;
      }
      return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
    }
    PetKill kill = context(PetKill.class);
    if (kill == null) {
      return Outcome.MISSED;
    }
    ExcavationLoot.Roll roll = loot.roll(getConfig().lootTable, ThreadLocalRandom.current());
    if (roll == null) {
      return Outcome.MISSED;
    }
    ExcavationFinds.unearthBones(this, use.player(), kill.at(), roll);
    ExcavationFidelity.cue(this, kill.at().add(0D, 0.4D, 0D), "bone_payout", FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Graves you dig send your pets at their dead, and a pet's kill there pays bone loot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more grave mobs.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Pets sent at the grave mob at levels 1, 2 and 3.", impact = "Higher values send more of your pack.")
    int[] petsByLevel = {2, 3, 5};
    @ConfigDoc(value = "Blocks around you to look for pets.", impact = "Higher values call pets from farther away.")
    double petRadius = 24D;
    @ConfigDoc(value = "Weighted bone loot formatted as MATERIAL:weight:min:max.", impact = "Changes what a pet's grave kill pays.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.BONE_TABLE);
  }
}
