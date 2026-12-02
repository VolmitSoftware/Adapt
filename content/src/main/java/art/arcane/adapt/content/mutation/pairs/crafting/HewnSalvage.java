package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.platform.value.Rgb;

/** Crafting leading Axes, first ability: an axe takes drops apart, and wooden things give back more planks. */
public final class HewnSalvage extends PairAbility<HewnSalvage.Config> {
  private Subscription hewKey = Subscription.NONE;

  public HewnSalvage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().woodShareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    hewKey = BindingRoute.on(this, CraftingDeclarations.BIND_HEWN_SALVAGE, (PlayerRef p) -> hew(p, false));
  }

  @Override
  public void unregister() {
    hewKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.OFF_HAND || !e.action().isRightClick()
        || !BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_HEWN_SALVAGE)) {
      return;
    }
    if (hew(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean hew(PlayerRef player, boolean gesture) {
    if ((gesture && !player.isSneaking()) || !isAxe(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0) {
      return false;
    }
    ItemEntityRef drop = Salvage.lookedAt(player);
    return drop != null && canSnatchItem(player, drop) && fire(player, null, drop.location(), false, drop);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemEntityRef drop = context(ItemEntityRef.class);
    if (drop == null || !drop.isValid()) {
      return Outcome.MISSED;
    }
    ItemRef source = drop.item().copy();
    List<ItemRef> half = Salvage.materials(source, 0.5D);
    if (half.isEmpty()) {
      return Outcome.MISSED;
    }
    boolean wood = isPlanks(half.getFirst().type());
    List<ItemRef> materials = wood ? Salvage.materials(source, byLevel(getConfig().woodShareByLevel, use.level())) : half;
    Salvage.replace(drop, materials);
    Salvage.wear(player, player.inventory().mainHand(), source.amount());
    cue(drop.location(), CraftingDeconstruction.deconstructCue(source, false, false, Rgb.of(0xC8A26B)), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.itemCrack(source), 14, 0, 0, 0, 0.15D, 0.15D)
        .sound(Sounds.ITEM_AXE_STRIP, 0.8F, 1.1F));
    return Outcome.INSTANT;
  }

  static boolean isAxe(Id type) {
    return type.path().endsWith("_axe");
  }

  static boolean isPlanks(Id type) {
    return type.path().endsWith("_planks");
  }

  @ConfigDescription("An axe takes dropped items apart as shears do, and wooden things give back more of their planks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the planks a wooden item gives back at levels 1, 2 and 3.", impact = "Higher values return more wood; 1 returns every plank.")
    double[] woodShareByLevel = {0.6D, 0.8D, 1D};
  }
}
