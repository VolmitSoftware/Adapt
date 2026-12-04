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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.crafting.CraftingBackpacks;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;

/**
 * Taming leading Crafting, first ability: click a wolf, llama or horse you own with a Boutilier backpack to strap it on
 * as a saddlebag; an empty backpack only. Sneak-click the pet with an empty hand to open the bag, and drops your bagged
 * wolf fetches go into it.
 */
public final class SaddlebagPets extends PairAbility<SaddlebagPets.Config> {
  private static final Set<Id> CARRIERS = Set.of(Id.minecraft("wolf"), Id.minecraft("llama"), Id.minecraft("trader_llama"),
      Id.minecraft("horse"), Id.minecraft("donkey"), Id.minecraft("mule"));
  private static final Id WOLF = Id.minecraft("wolf");
  private static final int ROW = 9;
  private static final int MAX_WINDOW = 54;
  private final WolfErrands errands = new WolfErrands();

  public SaddlebagPets(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
    requires(CraftingBackpacks.ID, TamingFetch.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().slotsByLevel, level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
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

  @Handle
  public void on(EntityDeathEvent e) {
    PetSaddlebags.spill(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void strap(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef pet = e.clicked();
    ItemRef hand = player.inventory().mainHand();
    if (e.hand() != Hand.MAIN_HAND || player.isSneaking() || !BackpackItem.ITEM.is(hand) || !CraftingBackpacks.isEmptyBackpack(hand) || !CARRIERS.contains(pet.type())
        || !PetEvents.ownedBy(pet, player) || getActiveLevel(player) <= 0 || PetEvents.level(CraftingBackpacks.ID, player) <= 0) {
      return;
    }
    int slots = byLevel(getConfig().slotsByLevel, getActiveLevel(player));
    int worn = PetSaddlebags.slots(pet);
    if (worn >= slots) {
      return;
    }
    e.setCancelled(true);
    PetSaddlebags.strap(pet, slots);
    hand.setAmount(hand.amount() - 1);
    player.inventory().setMainHand(hand.amount() <= 0 ? AdaptApi.platform().host().items().empty() : hand);
    if (worn > 0) {
      for (ItemRef rest : player.inventory().addItem(PetSaddlebags.backpack(worn))) {
        WolfErrands.drop(player.location(), player.uuid(), rest);
      }
    }
    cue(pet.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_SADDLEBAG_STRAP,
            FxArgs.builder().vector("direction", pet.location().direction()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.HAPPY_VILLAGER, 6, 0.4D));
  }

  /**
   * Sneak-clicking your bagged pet with an empty hand opens its bag. The bag is emptied into the window and filled back
   * from it on close, after anything Fetch put in meanwhile; what no longer fits comes to you.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef pet = e.clicked();
    int slots = PetSaddlebags.slots(pet);
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || !player.inventory().mainHand().isEmpty() || slots <= 0
        || !PetEvents.ownedBy(pet, player) || getActiveLevel(player) <= 0) {
      return;
    }
    e.setCancelled(true);
    int size = Math.min(MAX_WINDOW, ((slots + ROW - 1) / ROW) * ROW);
    StorageView view = AdaptApi.platform().menus().openStorage(player,
        Text.key(PairMessages.signatureKey(getSlot()) + ".title").resolve(player), size,
        (StorageView closed) -> stow(player, pet, closed));
    if (view == null) {
      return;
    }
    List<ItemRef> held = PetSaddlebags.empty(pet);
    for (int slot = 0; slot < held.size(); slot++) {
      if (slot < view.size()) {
        view.inventory().setItem(slot, held.get(slot));
      } else {
        handBack(player, held.get(slot));
      }
    }
  }

  private static void stow(PlayerRef owner, EntityRef pet, StorageView view) {
    int slots = PetSaddlebags.slots(pet);
    for (ItemRef stack : view.inventory().contents()) {
      if (stack == null || stack.isEmpty()) {
        continue;
      }
      ItemRef left = pet.isValid() ? PetSaddlebags.add(pet, stack, slots) : stack;
      if (left != null) {
        handBack(owner, left);
      }
    }
  }

  private static void handBack(PlayerRef owner, ItemRef stack) {
    for (ItemRef left : owner.inventory().addItem(stack)) {
      WolfErrands.drop(owner.location(), owner.uuid(), left);
    }
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (PetEvents.level(TamingFetch.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double range = getConfig().range;
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(range, range, range)) {
      if (sent >= getConfig().maxTrips) {
        break;
      }
      if (!(entity instanceof ItemEntityRef item) || errands.claimed(item.uuid()) || !item.canPlayerPickup()
          || (item.owner() != null && !player.uuid().equals(item.owner()))) {
        continue;
      }
      MobRef wolf = errands.idleWolf(player, getConfig().wolfRadius, item.location(),
          (MobRef candidate) -> WOLF.equals(candidate.type()) && PetSaddlebags.slots(candidate) > 0);
      if (wolf != null && errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          WolfErrands.item(item, SaddlebagPets::intoBag))) {
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static void intoBag(PlayerRef owner, MobRef wolf, ItemRef carried) {
    ItemRef left = PetSaddlebags.add(wolf, carried, PetSaddlebags.slots(wolf));
    if (left != null) {
      for (ItemRef rest : owner.inventory().addItem(left)) {
        WolfErrands.drop(wolf.location(), owner.uuid(), rest);
      }
    }
  }

  @ConfigDescription("Strap a backpack to a pet as a saddlebag you open by sneak-clicking it; your bagged wolf fetches into it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Slots in the saddlebag at levels 1, 2 and 3.", impact = "Higher values carry more.")
    int[] slotsByLevel = {9, 18, 27};
    @ConfigDoc(value = "Range around you in which a bagged wolf fetches drops, in blocks, as Fetch's own range.", impact = "Higher values fetch from farther.")
    double range = 9D;
    @ConfigDoc(value = "Radius around you searched for bagged wolves, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 24D;
    @ConfigDoc(value = "Most drops sent for each pass.", impact = "Higher values fetch more at once.")
    int maxTrips = 3;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
  }
}
