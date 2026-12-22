package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismField;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFlights;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Herbalism leading Tragoul, first ability: a Compost Cascade also takes the rotten flesh in your inventory, as much as
 * the composter has room for, and the rotten flesh, bones and Bone Harvest globes on the ground around it. Each globe
 * grows the crops in the cascade's reach.
 */
public final class GraveCompost extends PairAbility<GraveCompost.Config> {
  private static final DataKey<Byte> GLOBE = DataKey.adapt("tragoul-globe", DataCodecs.BYTE);
  private static final Id FLESH = Id.minecraft("rotten_flesh");
  private static final Set<Id> REMAINS = Set.of(FLESH, Id.minecraft("bone"));
  private static final int INVENTORY_SLOTS = 36;
  private static final int SCAN_BUDGET = 8192;
  private static final int GROUND_FLIGHTS = 4;
  private static final Rgb BLOOD = new Rgb(138, 30, 30);
  static final FlyInSpec REMAINS_FLIGHT = new FlyInSpec(1, 10, 0.6D, null);

  public GraveCompost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(HerbalismCompostCascade.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int stages = byLevel(getConfig().stagesPerGlobeByLevel, level);
    statLore(v, stages >= getConfig().fullStages ? "All" : Integer.toString(stages), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    BlockRef composter = HerbalismG4Parts.cascadeTarget(e);
    if (composter != null && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, composter.center(), false, composter);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef composter = context(BlockRef.class);
    PlayerRef player = use.player();
    HerbalismCompostCascade cascade = PairAbility.owned(HerbalismCompostCascade.ID, HerbalismCompostCascade.class);
    int cascadeLevel = HerbalismParts.level(HerbalismCompostCascade.ID, player);
    if (composter == null || cascade == null || cascadeLevel <= 0) {
      return Outcome.MISSED;
    }
    double radius = Math.min(getConfig().maxReach, cascade.getRadius(cascadeLevel));
    int remains = 0;
    int globes = 0;
    List<Remain> taken = new ArrayList<>();
    for (EntityRef entity : composter.world().nearbyEntities(composter.center().position(), radius, 3D, radius)) {
      if (!(entity instanceof ItemEntityRef item) || !item.isValid()) {
        continue;
      }
      if (!ProtectionProbes.attemptItemPickup(player, item, 0)) {
        continue;
      }
      if (item.data().has(GLOBE)) {
        globes++;
        taken.add(new Remain(item.item().copy(), item.location()));
        item.remove();
      } else if (REMAINS.contains(item.item().type())) {
        remains += item.item().amount();
        taken.add(new Remain(item.item().copy(), item.location()));
        item.remove();
      }
    }
    boolean fromHand = false;
    if (cascade.preferenceEnabled(player, HerbalismCompostCascade.INVENTORY)) {
      int perLevel = Math.max(1, getConfig().remainsPerLevel);
      int room = (HerbalismG4Parts.FULL_COMPOSTER - Math.max(0, HerbalismG4Parts.level(composter))) * perLevel - remains;
      int flesh = takeFlesh(player.inventory(), room);
      remains += flesh;
      fromHand = flesh > 0;
    }
    if (remains <= 0 && globes <= 0) {
      return Outcome.MISSED;
    }
    HerbalismG4Parts.fill(composter, remains / Math.max(1, getConfig().remainsPerLevel));
    if (globes > 0) {
      int stages = byLevel(getConfig().stagesPerGlobeByLevel, use.level()) * globes;
      int[] left = {getConfig().maxCropsPerCascade};
      HerbalismField.scan(composter.world(), composter.center(), radius, SCAN_BUDGET, (BlockRef crop) -> {
        BlockStateRef state = crop.state();
        if (left[0] > 0 && state.age() >= 0 && state.age() < state.maxAge()
            && HerbalismParts.grow(this, player, crop, stages) > 0) {
          left[0]--;
        }
      });
    }
    graveFx(player, composter, taken, fromHand, globes);
    return Outcome.INSTANT;
  }

  /** The remains fly into the bin; when they land, blood veins seep out from its base. */
  private void graveFx(PlayerRef player, BlockRef composter, List<Remain> taken, boolean fromHand, int globes) {
    Loc mouth = composter.center().add(0D, HerbalismFlights.COMPOST_MOUTH, 0D);
    taken.sort(Comparator.comparingInt((Remain remain) -> remain.item().amount()).reversed());
    for (Remain remain : taken.subList(0, Math.min(GROUND_FLIGHTS, taken.size()))) {
      ItemRef one = remain.item().copy();
      one.setAmount(1);
      HerbalismFlights.fly(this, player, one, remain.at(), mouth, REMAINS_FLIGHT);
    }
    if (fromHand) {
      HerbalismFlights.fly(this, player, AdaptApi.platform().host().items().create(FLESH, 1),
          FxAnchors.hand(player, Hand.MAIN_HAND), mouth, REMAINS_FLIGHT);
    }
    int landing = REMAINS_FLIGHT.travelTicks();
    HerbalismFidelity.cue(this, composter.center(), "grave_compost", FxArgs.builder().integer("globes", globes).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter ignored) -> FxTimeline.at(this, composter.center(),
            FxKind.AESTHETIC, player).duration(landing + 1).priority(FxPriority.TRANSITION)
            .frame((FxEmitter fx, int tick, double progress) -> {
              if (tick == landing) {
                fx.ring(Particles.dust(BLOOD, 1F), 1.2D, 6, -0.45D).sound(Sounds.BLOCK_BONE_BLOCK_PLACE, 0.6F, 0.8F);
              }
            }).start());
  }

  private record Remain(ItemRef item, Loc at) {
  }

  /** Takes up to {@code most} rotten flesh from the main inventory; the count taken. Bones stay, as bone meal is worth more. */
  private static int takeFlesh(PlayerInventoryRef inventory, int most) {
    int taken = 0;
    int slots = Math.min(INVENTORY_SLOTS, inventory.size());
    for (int slot = 0; slot < slots && taken < most; slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack == null || !FLESH.equals(stack.type())) {
        continue;
      }
      int used = Math.min(stack.amount(), most - taken);
      taken += used;
      if (used >= stack.amount()) {
        inventory.clear(slot);
      } else {
        stack.setAmount(stack.amount() - used);
        inventory.setItem(slot, stack);
      }
    }
    return taken;
  }

  @ConfigDescription("Compost Cascade takes rotten flesh from your inventory and remains and globes around it; globes grow the crops in its reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Growth stages each globe gives the crops in reach at levels 1, 2 and 3.", impact = "Higher values ripen the field faster per globe.")
    int[] stagesPerGlobeByLevel = {2, 4, 16};
    @ConfigDoc(value = "Stages at or above which a globe counts as growing crops fully.", impact = "Only changes how the stat reads.")
    int fullStages = 16;
    @ConfigDoc(value = "Rotten flesh or bones for each composter level.", impact = "Lower values fill the composter faster.")
    int remainsPerLevel = 2;
    @ConfigDoc(value = "Farthest from the composter remains are taken and crops grown, in blocks, at most the cascade's own reach.", impact = "Higher values reach further at more work per cascade.")
    double maxReach = 8D;
    @ConfigDoc(value = "Most crops one cascade grows from globes.", impact = "Lower values keep each cascade's work small.")
    int maxCropsPerCascade = 96;
  }
}
