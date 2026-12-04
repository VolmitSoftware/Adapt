package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Pickaxes leading Brewing, second ability: drinking a potion with a pickaxe in the other hand repairs the pickaxe. */
public final class TemperedDraught extends PairAbility<TemperedDraught.Config> {
  private static final Id POTION = Id.minecraft("potion");

  public TemperedDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    requires(PickaxeSignals.REPAIR_RHYTHM);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().repairByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !POTION.equals(e.item().type()) || getActiveLevel(player) <= 0
        || !PickaxeSignals.anyActive(player, PickaxeSignals.REPAIR_RHYTHM, PickaxeSignals.ETERNAL_PICK)) {
      return;
    }
    Hand other = e.hand() == Hand.OFF_HAND ? Hand.MAIN_HAND : Hand.OFF_HAND;
    ItemRef pickaxe = player.inventory().hand(other);
    if (!ItemKinds.isPickaxe(pickaxe) || pickaxe.damage() <= 0) {
      return;
    }
    fire(player, null, player.location(), false, other);
  }

  @Override
  public Outcome run(BlockUse use) {
    Hand hand = context(Hand.class);
    if (hand == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef pickaxe = player.inventory().hand(hand);
    if (!ItemKinds.isPickaxe(pickaxe) || pickaxe.damage() <= 0) {
      return Outcome.MISSED;
    }
    pickaxe.setDamage(Math.max(0, pickaxe.damage() - byLevel(getConfig().repairByLevel, use.level())));
    player.inventory().setHand(hand, pickaxe);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_POTION_RUN, FxArgs.EMPTY, FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0, 1.2D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.WAX_ON, 6, 0, 0.3D, 0, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Drinking a potion with a pickaxe in the other hand repairs the pickaxe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability restored per drink at levels 1, 2 and 3.", impact = "Higher values repair more per potion.")
    int[] repairByLevel = {20, 35, 50};

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 60_000L, 60_000L};
    }
  }
}
