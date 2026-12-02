package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Herbalism leading Crafting, third ability: before a Compost Cascade, the produce around the composter and in your
 * inventory is baled: nine wheat into a hay bale, nine melon slices into a melon, nine dried kelp into a block.
 */
public final class BalingComposter extends PairAbility<BalingComposter.Config> {
  private Subscription cascadeHook = Subscription.NONE;

  private static final Id COMPOSTER = Id.minecraft("composter");
  private static final int PER_BLOCK = 9;
  private static final int SLOTS = 36;
  private static final int MAX_ITEM_ENTITIES = 64;
  private static final Map<Id, Id> BALES = Map.of(
      Id.minecraft("wheat"), Id.minecraft("hay_block"),
      Id.minecraft("melon_slice"), Id.minecraft("melon"),
      Id.minecraft("dried_kelp"), Id.minecraft("dried_kelp_block"));

  public BalingComposter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pullRadiusByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    cascadeHook = HerbalismCompostCascade.PRESSES.before(this, (PlayerRef player) -> {
      BlockRef composter = HerbalismCompostCascade.aimedComposter(player);
      if (composter != null) {
        compost(player, composter);
      }
    });
  }

  @Override
  public void unregister() {
    cascadeHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef composter = e.clickedBlock();
    if (composter != null && player.isSneaking() && BindingRoute.vanilla(player, HerbalismDeclarations.COMPOST_CASCADE)) {
      compost(player, composter);
    }
  }

  private void compost(PlayerRef player, BlockRef composter) {
    if (!COMPOSTER.equals(composter.type()) || player.hasCooldown(COMPOSTER) || getActiveLevel(player) <= 0
        || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0) {
      return;
    }
    fire(player, null, composter.center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc center = use.center();
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().pullRadiusByLevel, use.level());
    List<Id> units = new ArrayList<>(BALES.keySet());
    int[] loose = new int[units.size()];
    List<ItemEntityRef> pulled = new ArrayList<>();
    int seen = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(entity instanceof ItemEntityRef drop) || !drop.isValid() || seen++ >= MAX_ITEM_ENTITIES) {
        continue;
      }
      ItemRef stack = drop.item();
      int index = units.indexOf(stack.type());
      if (index >= 0 && ItemKinds.isItem(stack)) {
        loose[index] += stack.amount();
        pulled.add(drop);
      }
    }
    PlayerInventoryRef inventory = player.inventory();
    int[] carried = new int[units.size()];
    int slots = Math.min(SLOTS, inventory.size());
    for (int slot = 0; slot < slots; slot++) {
      ItemRef stack = inventory.item(slot);
      int index = stack == null ? -1 : units.indexOf(stack.type());
      if (index >= 0) {
        carried[index] += stack.amount();
      }
    }
    int bales = 0;
    for (int index = 0; index < units.size(); index++) {
      bales += (loose[index] + carried[index]) / PER_BLOCK;
    }
    if (bales <= 0) {
      return Outcome.MISSED;
    }
    for (ItemEntityRef drop : pulled) {
      drop.remove();
    }
    List<ItemRef> made = new ArrayList<>();
    for (int index = 0; index < units.size(); index++) {
      Id unit = units.get(index);
      int total = loose[index] + carried[index];
      int blocks = total / PER_BLOCK;
      int fromInventory = Math.max(0, (blocks * PER_BLOCK) - loose[index]);
      if (fromInventory > 0) {
        inventory.removeItem(unit, fromInventory);
      }
      int looseLeft = Math.max(0, loose[index] - (blocks * PER_BLOCK));
      if (looseLeft > 0) {
        made.add(items(unit, looseLeft));
      }
      if (blocks > 0) {
        made.add(items(BALES.get(unit), blocks));
      }
    }
    HerbalismG1Parts.give(player, made);
    cue(center, new FxCue(Id.adapt("herbalism/bale"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.COMPOSTER, 10, 0.6D));
    return Outcome.INSTANT;
  }

  private static ItemRef items(Id type, int amount) {
    return AdaptApi.platform().host().items().create(type, amount);
  }

  @ConfigDescription("Compost Cascade bales wheat, melon slices and dried kelp into blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far around the composter loose produce is pulled in at levels 1, 2 and 3, in blocks.", impact = "Higher values gather more of the field.")
    double[] pullRadiusByLevel = {3D, 4D, 5D};
  }
}
