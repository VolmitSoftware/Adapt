package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftInflatedPocketDimension;
import art.arcane.adapt.content.adaptation.rift.RiftItemMoves;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Rift leading Herbalism, second ability: when a hotbar seed stack Seed Sower (Wildgrowth's sowing for a mutated
 * player) sows from runs out, Inflated Pocket Dimension (Pocket Realm's) brings the same seeds out of your ender chest
 * into that slot, so the sowing keeps going.
 */
public final class SeedSupply extends PairAbility<SeedSupply.Config> {
  private static final int HOTBAR_SLOTS = 9;
  private final Map<UUID, Id[]> sown = playerState();

  public SeedSupply(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
    requires(HerbalismSeedSower.ID, RiftInflatedPocketDimension.ID);
    setInterval(RiftMagnetPulls.PULSE_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().seedsByLevel, level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    HerbalismSeedSower sower = PairAbility.owned(HerbalismSeedSower.ID, HerbalismSeedSower.class);
    RiftInflatedPocketDimension pocket = PairAbility.owned(RiftInflatedPocketDimension.ID,
        RiftInflatedPocketDimension.class);
    if (sower == null || pocket == null) {
      return;
    }
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null && player.isOnline()) {
        withPlayerThread(player, () -> watch(player, sower, pocket));
      }
    }
  }

  private void watch(PlayerRef player, HerbalismSeedSower sower, RiftInflatedPocketDimension pocket) {
    ToIntFunction<Adaptation<?>> levelOf = (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player);
    if (getActiveLevel(player) <= 0 || Mutations.level(sower, levelOf) <= 0 || Mutations.level(pocket, levelOf) <= 0) {
      return;
    }
    Id[] seeds = sown.computeIfAbsent(player.uuid(), (UUID ignored) -> new Id[HOTBAR_SLOTS]);
    boolean ranOut = false;
    for (int slot = 0; slot < HOTBAR_SLOTS; slot++) {
      ItemRef stack = player.inventory().item(slot);
      if (ItemKinds.isItem(stack)) {
        seeds[slot] = HerbalismSeedSower.cropType(stack.type()) != null
            && stack.isSimilar(AdaptApi.platform().host().items().create(stack.type(), 1)) ? stack.type() : null;
      } else if (seeds[slot] != null) {
        ranOut = true;
      }
    }
    if (ranOut) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Id[] seeds = sown.get(player.uuid());
    if (seeds == null) {
      return Outcome.MISSED;
    }
    int budget = byLevel(getConfig().seedsByLevel, use.level());
    int refilled = 0;
    for (int slot = 0; slot < HOTBAR_SLOTS && refilled < budget; slot++) {
      Id seed = seeds[slot];
      if (seed == null || ItemKinds.isItem(player.inventory().item(slot))) {
        continue;
      }
      seeds[slot] = null;
      ItemRef unit = AdaptApi.platform().host().items().create(seed, 1);
      int room = Math.min(budget - refilled, AdaptApi.platform().host().items().maxStackSize(seed));
      List<ItemRef> taken = RiftItemMoves.takeMatching(player.enderChest(), room,
          (ItemRef stack) -> seed.equals(stack.type()) && stack.isSimilar(unit));
      if (taken.isEmpty()) {
        continue;
      }
      int amount = RiftItemMoves.total(taken);
      player.inventory().setItem(slot, taken.getFirst().copyWithAmount(amount));
      RiftFidelity.toPlayer(this, player, taken.getFirst().copyWithAmount(1), player.eyeLocation().add(0D, 0.7D, 0D));
      seeds[slot] = seed;
      refilled += amount;
    }
    if (refilled <= 0) {
      return Outcome.MISSED;
    }
    RiftVoidMagnet.pullFx(this, player, refilled);
    return Outcome.INSTANT;
  }

  @ConfigDescription("When Wildgrowth empties a hotbar seed stack, refill it from your ender chest. Named and special seeds stay put.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most seeds one refill takes from the ender chest at levels 1, 2 and 3.", impact = "Higher values keep a field going longer between refills; one stack is the most a slot holds.")
    int[] seedsByLevel = {24, 48, 64};
  }
}
