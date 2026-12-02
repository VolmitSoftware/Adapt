package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Set;

/** Pickaxes leading Herbalism, second ability: a Quarry Sense scan also outlines the signs of a lush cave. */
public final class LushSense extends PairAbility<LushSense.Config> {
  static final Set<Id> LUSH = Set.of(Id.minecraft("rooted_dirt"), Id.minecraft("spore_blossom"), Id.minecraft("azalea"),
      Id.minecraft("flowering_azalea"), Id.minecraft("moss_block"), Id.minecraft("hanging_roots"));
  private static final Rgb GREEN = new Rgb(90, 200, 80);

  private Subscription key = Subscription.NONE;

  public LushSense(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spore_blossom"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().radiusShareByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.QUARRY_SENSE, (PlayerRef player) -> pressed(player));
  }

  @Override
  public void unregister() {
    key.cancel();
    key = Subscription.NONE;
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.QUARRY_SENSE) || getActiveLevel(player) <= 0 || !PickaxeSignals.quarryScan(e)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  private void pressed(PlayerRef player) {
    if (player.isOnline() && getActiveLevel(player) > 0 && PickaxeSignals.quarryKey(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    int radius = Math.max(4, (int) Math.round(getConfig().scanRadius * byLevel(getConfig().radiusShareByLevel, use.level())));
    PickaxeSignals.reveal(this, use.player(), radius, getConfig().maxMarks, LUSH::contains, getConfig().glowTicks,
        (Id type) -> GREEN);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Quarry Sense scan also outlines rooted dirt, azalea and spore blossoms.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the survey radius searched at levels 1, 2 and 3.", impact = "Higher values find lush caves farther away.")
    double[] radiusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Full survey radius in blocks before the level share.", impact = "Higher values search farther but read more blocks.")
    int scanRadius = 24;
    @ConfigDoc(value = "Most lush markers outlined per scan.", impact = "Higher values show more at once.")
    int maxMarks = 10;
    @ConfigDoc(value = "Ticks the outlines last.", impact = "Higher values keep them shown longer.")
    int glowTicks = 200;
  }
}
