package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneCatches;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneFishersFantasy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/** Crafting leading Seaborne, third ability: rods you craft roll Masterwork, and a Masterwork rod lands more bonus catches. */
public final class NetMaker extends PairAbility<NetMaker.Config> {
  private static final Id ROD = Id.minecraft("fishing_rod");
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef rod) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, rod, 1D, ThreadLocalRandom.current()::nextDouble) : rod);

  public NetMaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tropical_fish"));
    requires(SeaborneFishersFantasy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (ROD.equals(e.currentItem().type()) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    if (e.state() != PlayerFishEvent.State.CAUGHT_FISH || !Forging.isMasterwork(rod(player)) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!Parents.learned(player, SeaborneFishersFantasy.ID) || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    SeaborneCatches.award(player, getConfig().bonusXp);
    Vec3 look = player.location().direction();
    Loc line = player.eyeLocation().add(look.x() * getConfig().lineBlocks, -1D, look.z() * getConfig().lineBlocks);
    FlyInPort.current().fly(AdaptApi.platform().host().items().create(Id.minecraft("cod"), 1), line, player,
        new FlyInSpec(1, 12, 1.2D, null));
    Loc chest = player.location().add(0, 1, 0);
    cue(chest, new FxCue(CraftingPairCues.NET_MAKER, FxArgs.builder().vector("line", line.position().subtract(chest.position()))
            .build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
        .particle(Particles.SPLASH, 8, 0, 0.2D, 0, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  private static ItemRef rod(PlayerRef player) {
    ItemRef main = player.inventory().mainHand();
    return ROD.equals(main.type()) ? main : player.inventory().offHand();
  }

  @ConfigDescription("Fishing rods you craft roll Masterwork, and fishing with a Masterwork rod adds a chance of a Fisher's Fantasy bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra bonus chance per catch at levels 1, 2 and 3.", impact = "Higher values give bonus catches more often.")
    double[] chanceByLevel = {0.05D, 0.1D, 0.15D};
    @ConfigDoc(value = "Experience orbs a bonus catch awards, as Fisher's Fantasy does.", impact = "Higher values make each bonus richer.")
    int bonusXp = 4;
    @ConfigDoc(value = "Blocks out along your look where the bonus catch starts its flight in where clients draw fly-ins.", impact = "Higher values start it farther out.")
    double lineBlocks = 5D;
  }
}
