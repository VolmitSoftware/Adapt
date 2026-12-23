package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthPockets;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Stealth, second ability: a pet's first bite on a pillager, vindicator or piglin can roll Cutpurse's
 * steal, and the pet brings what it took back to you.
 */
public final class CutpurseHound extends PairAbility<CutpurseHound.Config> {
  private static final Set<Id> MARKS = Set.of(Id.minecraft("pillager"), Id.minecraft("vindicator"), Id.minecraft("piglin"),
      Id.minecraft("piglin_brute"), Id.minecraft("evoker"));
  private static final DataKey<Byte> BITTEN = DataKey.adapt("taming_cutpurse_bitten", DataCodecs.BYTE);
  private final WolfErrands errands = new WolfErrands(this);

  public CutpurseHound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_nugget"));
    requires(DeathMark.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    errands.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    errands.on(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    errands.abort(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !MARKS.contains(e.entity().type()) || !(e.entity() instanceof MobRef mark)) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || !(pet instanceof MobRef) || mark.data().has(BITTEN) || StealthPockets.picked(mark)
        || getActiveLevel(owner) <= 0 || PetEvents.level(DeathMark.ID, owner) <= 0) {
      return;
    }
    mark.data().set(BITTEN, (byte) 1);
    fire(owner, mark, mark.location(), false, pet);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    LivingRef mark = use.target();
    PlayerRef owner = use.player();
    if (!(pet instanceof MobRef carrier) || mark == null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<ItemRef> rolled = AdaptApi.platform().host().animals().rollLoot(mark, owner, (float) getConfig().lootQuality,
        ThreadLocalRandom.current());
    ItemRef stolen = null;
    for (ItemRef stack : rolled) {
      if (stack != null && !stack.isEmpty() && !stack.type().isAir()) {
        stolen = stack.copy();
        break;
      }
    }
    if (stolen == null) {
      return Outcome.MISSED;
    }
    WolfErrands.Load load = WolfErrands.stack(stolen, WolfErrands.toInventory());
    if (!errands.send(owner, carrier, carrier.location(), null, getConfig().walkSpeed, getConfig().tripMillis,
        (MobRef thief) -> load)) {
      load.deliver(owner, carrier);
    }
    cue(mark.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_CUTPURSE,
            FxArgs.builder().vector("to", carrier.location().add(0, 0.6D, 0).position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback.burst(Particles.WAX_ON, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your pet's first bite on a raider or piglin can steal from it and bring you the loot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the first bite steals, at levels 1, 2 and 3.", impact = "Higher values steal more often.")
    double[] chanceByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "Loot quality of the steal, as Cutpurse rolls it.", impact = "Higher values steal better loot.")
    double lootQuality = 1D;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 20_000L;
  }
}
