package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Brewing, second ability: chop logs with an empty glass bottle in the off hand and the bottle slowly
 * fills with sap. A full one becomes a Bottled Absorption potion.
 */
public final class SapBottling extends PairAbility<SapBottling.Config> {
  private static final Id BOTTLE = Id.minecraft("glass_bottle");
  private static final Id ABSORPTION = Id.minecraft("absorption");
  private final Map<UUID, Integer> sap = new ConcurrentHashMap<>();

  public SapBottling(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    registerPairItem("bottled_absorption", this::potion);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsPerBottleByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (e.protectionProbe() || off == null || !(BOTTLE.equals(off.type()) || AxesDeclarations.SAP_BOTTLE.is(off))
        || !ItemKinds.isAxe(player.inventory().mainHand())
        || !ItemKinds.isLog(e.block().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    sap.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (Declarations.registered()) {
      return fill(player, use.level());
    }
    int filled = sap.merge(player.uuid(), 1, Integer::sum);
    int needed = byLevel(getConfig().logsPerBottleByLevel, use.level());
    if (filled < needed) {
      HudStatus.show(player, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".progress")
          .with("logs", filled).with("needed", needed).resolve());
      return Outcome.MISSED;
    }
    ItemRef off = player.inventory().offHand();
    if (off == null || !BOTTLE.equals(off.type())) {
      return Outcome.MISSED;
    }
    sap.remove(player.uuid());
    if (off.amount() > 1) {
      off.setAmount(off.amount() - 1);
      player.inventory().setOffHand(off);
      for (ItemRef left : player.inventory().addItem(potion())) {
        player.world().dropItem(player.location().position(), left);
      }
    } else {
      player.inventory().setOffHand(potion());
    }
    fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .burst(Particles.WAX_ON, 6, 0.3D)
        .sound(Sounds.ITEM_BUNDLE_INSERT, 0.6F, 1.4F);
    return Outcome.INSTANT;
  }

  /** The registered path: the off-hand bottle becomes a sap bottle that fills a stage per log, then the potion. */
  private Outcome fill(PlayerRef player, int level) {
    ItemRef off = player.inventory().offHand();
    boolean sapping = AxesDeclarations.SAP_BOTTLE.is(off);
    if (off == null || (!sapping && !BOTTLE.equals(off.type()))) {
      return Outcome.MISSED;
    }
    int need = byLevel(getConfig().logsPerBottleByLevel, level);
    int stage = (sapping ? AxesDeclarations.SAP_BOTTLE.read(off).orElse(0) : 0) + 1;
    ItemRef next = stage >= need ? Potions.vanilla(Potions.Type.REGULAR, AdaptIds.Potions.ABSORPTION)
        : AxesDeclarations.SAP_BOTTLE.create(Integer.valueOf(stage));
    if (off.amount() > 1) {
      off.setAmount(off.amount() - 1);
      for (ItemRef left : player.inventory().addItem(off)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    player.inventory().setOffHand(next);
    if (stage < need) {
      return Outcome.MISSED;
    }
    AxesKit.cue(this, player.location().add(0D, 1D, 0D), AxesDeclarations.CUE_SAP_FULL, FxArgs.EMPTY,
        FxPriority.TRANSITION, player, () -> {
        });
    return Outcome.INSTANT;
  }

  /** The Bottled Absorption potion Brewing brews. */
  ItemRef potion() {
    return Potions.of(Potions.Type.REGULAR)
        .setName(Text.key("adapt.brewing.absorption.name").resolve())
        .setColor(Rgb.of(0x808080))
        .addEffect(ABSORPTION, getConfig().absorptionTicks, 0, true, true, true)
        .build();
  }

  @ConfigDescription("Chopping logs with an empty bottle in the off hand fills it into a Bottled Absorption potion.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Logs per filled bottle at levels 1, 2 and 3.", impact = "Lower values fill bottles faster.")
    int[] logsPerBottleByLevel = {16, 12, 8};
    @ConfigDoc(value = "Ticks of Absorption the sap potion gives, as Bottled Absorption does.", impact = "Higher values make the potion last longer.")
    int absorptionTicks = 1_200;
  }
}
