package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/**
 * Pickaxes leading Golemancy, second ability: chipping iron or copper ore with Ore Chisel near a hurt golem sends the
 * chips straight into mending it instead of to you.
 */
public final class ChiselFeed extends PairAbility<ChiselFeed.Config> {
  private static final int CHIP_FLIGHT_TICKS = 10;
  private Subscription key = Subscription.NONE;

  public ChiselFeed(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().golemRadiusByLevel, level), 1);
    statLore(v, byLevel(getConfig().healByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.CHISEL, (PlayerRef player) -> pressed(player, player.targetBlock(5)));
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
    if (!BindingRoute.vanilla(e.player(), PickaxesDeclarations.Bindings.CHISEL) || e.action() != InteractAction.RIGHT_CLICK_BLOCK
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    pressed(e.player(), e.clickedBlock());
  }

  private void pressed(PlayerRef player, @Nullable BlockRef ore) {
    if (!player.isOnline() || ore == null || !feeds(ore.type()) || getActiveLevel(player) <= 0
        || !PickaxeSignals.chiselKey(player)) {
      return;
    }
    GolemHandle golem = OwnedGolems.nearest(player, ore.center(), byLevel(getConfig().golemRadiusByLevel, getActiveLevel(player)),
        ChiselFeed::hurt);
    if (golem != null) {
      fire(player, null, ore.center(), Mutations.farmed(ore), golem.entity());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef body = context(MobRef.class);
    if (body == null || !body.isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    ItemRef hand = player.inventory().mainHand();
    if (!ItemKinds.isPickaxe(hand) || hand.damage() + getConfig().durability >= hand.maxDamage()) {
      return Outcome.MISSED;
    }
    hand.setDamage(hand.damage() + getConfig().durability);
    player.inventory().setMainHand(hand);
    double heal = byLevel(getConfig().healByLevel, use.level());
    ItemRef chip = use.at() == null ? null : PickaxeChisel.getDropFor(player.world().blockAt(use.at()).type());
    if (chip != null && !chip.isEmpty() && FlyInPort.current().available()
        && FlyInPort.current().fly(chip, use.at(), body, new FlyInSpec(3, CHIP_FLIGHT_TICKS, 0.5D, null))) {
      AdaptApi.scheduler().runEntity(body, () -> {
        body.setHealth(Math.min(body.maxHealth(), body.health() + heal));
        cue(body, FxCue.of(PickaxesDeclarations.CUE_CHIP_MEND), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
            (FxEmitter fallback) -> {
            });
      }, CHIP_FLIGHT_TICKS);
      return Outcome.INSTANT;
    }
    body.setHealth(Math.min(body.maxHealth(), body.health() + heal));
    fx(body.location().add(0, 1D, 0), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .particle(Particles.HAPPY_VILLAGER, 6, 0, 0.4D, 0, 0.4D, 0D)
        .sound(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.6F, 1.3F);
    return Outcome.INSTANT;
  }

  static boolean feeds(Id ore) {
    String path = ore.path();
    return path.endsWith("iron_ore") || path.endsWith("copper_ore");
  }

  static boolean hurt(GolemHandle golem) {
    MobRef body = golem.entity();
    return body != null && body.isValid() && body.health() < body.maxHealth();
  }

  @ConfigDescription("Chipping iron or copper ore near a hurt golem mends the golem with the chips.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the hurt golem at levels 1, 2 and 3.", impact = "Higher values feed golems farther away.")
    int[] golemRadiusByLevel = {6, 8, 12};
    @ConfigDoc(value = "Health each chip mends at levels 1, 2 and 3.", impact = "Higher values mend faster.")
    int[] healByLevel = {2, 3, 4};
    @ConfigDoc(value = "Pickaxe durability spent per chip.", impact = "Higher values wear the pickaxe faster.")
    int durability = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
