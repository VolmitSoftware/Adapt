package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pickaxes leading Golemancy, first ability: with Autosmelt learned, iron, gold and copper you mine near one of your
 * golems are smelted and the ingots come to your inventory; an Ember rune on the golem raises Autosmelt's extra ingot
 * chance.
 */
public final class EmberSmelter extends PairAbility<EmberSmelter.Config> {
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");

  public EmberSmelter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blast_furnace"));
    requires(PickaxeSignals.AUTOSMELT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().golemRadius, 1);
    statLore(v, Format.f(byLevel(getConfig().extraChanceFactorByLevel, level), 2) + "x", 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  // Ahead of Motherlode's HIGHEST smelt, so the raw drop is still there to smelt at the Ember chance.
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    Id ore = e.brokenState().type();
    ItemRef tool = player.inventory().mainHand();
    int level = getActiveLevel(player);
    if (level <= 0 || !metal(ore) || e.items().isEmpty() || !ItemKinds.isPickaxe(tool)
        || tool.enchantments().containsKey(SILK_TOUCH)) {
      return;
    }
    GolemHandle golem = OwnedGolems.nearest(player, e.block().center(), getConfig().golemRadius,
        (GolemHandle handle) -> true);
    if (golem != null) {
      fire(player, null, e.block().center(), Mutations.farmed(e.block()), new Smelt(e, golem.entity(), ember(golem)));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Smelt smelt = context(Smelt.class);
    if (smelt == null) {
      return Outcome.MISSED;
    }
    BlockDropItemEvent e = smelt.event();
    PlayerRef player = use.player();
    int autosmelt = PickaxeSignals.level(PickaxeSignals.AUTOSMELT, player);
    int chanceLevel = smelt.ember()
        ? (int) Math.round(autosmelt * byLevel(getConfig().extraChanceFactorByLevel, use.level()))
        : autosmelt;
    if (autosmelt <= 0 || !PickaxeAutosmelt.replaceRawDrops(e, e.brokenState().type(), this, chanceLevel)) {
      return Outcome.MISSED;
    }
    Id ingot = PickaxeAutosmelt.getIngotFor(e.brokenState().type());
    List<ItemEntityRef> items = new ArrayList<>(e.items());
    for (ItemEntityRef item : items) {
      if (!item.item().type().equals(ingot)) {
        continue;
      }
      if (FlyInPort.current().available()) {
        Loc from = smelt.golem() != null ? smelt.golem().location().add(0, 1.2D, 0) : item.location();
        FlyInPort.current().fly(item.item().copy(), from, player, FlyInSpec.SINGLE);
      }
      for (ItemRef left : player.inventory().addItem(item.item().copy())) {
        player.world().dropItem(player.location().position(), left);
      }
      e.items().remove(item);
      item.remove();
    }
    if (smelt.golem() != null) {
      Loc golem = smelt.golem().location().add(0, 1.5D, 0);
      cue(golem, new FxCue(PickaxesDeclarations.CUE_GOLEM_SMELT, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.particle(Particles.FLAME, smelt.ember() ? 8 : 4, 0, 0.3D, 0, 0.3D, 0.02D));
    }
    return Outcome.INSTANT;
  }

  /** The drop event a nearby golem smelts, that golem, and whether it carries an Ember rune. */
  private record Smelt(BlockDropItemEvent event, @Nullable MobRef golem, boolean ember) {
  }

  static boolean metal(Id ore) {
    String path = ore.path();
    return PickaxeAutosmelt.getIngotFor(ore) != null && (path.contains("iron") || path.contains("gold") || path.contains("copper"));
  }

  static boolean ember(GolemHandle golem) {
    for (GolemRune rune : golem.state().runes()) {
      if (rune.aspect() == GolemRuneType.EMBER) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Your nearest golem smelts the iron, gold and copper you mine at Autosmelt's chance, raised by an Ember rune.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the golem.", impact = "Higher values let the golem stand farther off.")
    int golemRadius = 8;
    @ConfigDoc(value = "Times Autosmelt's extra ingot chance at levels 1, 2 and 3.", impact = "Higher values smelt more ingots.")
    double[] extraChanceFactorByLevel = {1.5D, 2D, 3D};
  }
}
