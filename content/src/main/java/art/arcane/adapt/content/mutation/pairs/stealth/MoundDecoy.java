package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;

/**
 * Stealth leading Excavation, second ability: a Shadow Decoy left with a soft ground block in your main hand is packed
 * from it and stands longer. The block is used up.
 */
public final class MoundDecoy extends PairAbility<MoundDecoy.Config> {
  private static final long WATCH_TICKS = 5L;
  private static final Map<String, String> BREAK_SOUNDS = Map.ofEntries(Map.entry("sand", "sand"),
      Map.entry("red_sand", "sand"), Map.entry("grass_block", "grass"), Map.entry("podzol", "grass"),
      Map.entry("mycelium", "grass"), Map.entry("mud", "mud"), Map.entry("soul_sand", "soul_sand"),
      Map.entry("soul_soil", "soul_soil"), Map.entry("snow", "snow"), Map.entry("snow_block", "snow"),
      Map.entry("rooted_dirt", "rooted_dirt"), Map.entry("muddy_mangrove_roots", "muddy_mangrove_roots"));
  private final DecoyWatch watch = new DecoyWatch();
  private Subscription decoyKey = Subscription.NONE;

  public MoundDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lifetimeByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    spotted(e.player());
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::spotted);
  }

  private void spotted(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null && ExcavationSoftFall.isSoftGround(player.inventory().mainHand().type())) {
      fire(player, null, decoy.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = inventory.mainHand();
    if (!ExcavationSoftFall.isSoftGround(held.type()) || held.amount() <= 0) {
      return Outcome.MISSED;
    }
    EntityRef decoy = DecoyTime.lengthen(player, byLevel(getConfig().lifetimeByLevel, use.level()));
    if (decoy == null) {
      return Outcome.MISSED;
    }
    watch.spawned(player);
    Id block = held.type();
    if (held.amount() == 1) {
      inventory.setMainHand(AdaptApi.platform().host().items().empty());
    } else {
      held.setAmount(held.amount() - 1);
      inventory.setMainHand(held);
    }
    Decoy registered = StealthKit.registered(decoy);
    pack(decoy.location(), block, player);
    if (registered != null && registered.coat(block)) {
      crumbleWhenDone(registered, block, player, decoy.location());
    }
    return Outcome.lasting(decoy, Math.max(1, (int) Math.round(DecoyTime.ticks(player)
        * byLevel(getConfig().lifetimeByLevel, use.level()))));
  }

  /** A little grit at the decoy's feet as the block is packed. */
  private void pack(Loc at, Id block, PlayerRef owner) {
    ParticleSpec grit = Particles.blockCrack(AdaptApi.platform().host().items().blockState(block));
    Id sound = Id.minecraft("block." + BREAK_SOUNDS.getOrDefault(block.path(), "gravel") + ".place");
    cue(at, new FxCue(StealthDeclarations.cue("mound_pack"), FxArgs.builder().id("block", block).id("sound", sound).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
        .particle(grit, 3, 0, 0.12D, 0, 0.13D, 0.04D)
        .sound(sound, 0.42F, 0.92F));
  }

  /** Watches the packed decoy and crumbles it into its block when it goes, wherever it stood last. */
  private void crumbleWhenDone(Decoy decoy, Id block, PlayerRef owner, Loc last) {
    if (decoy.active() && decoy.entity() != null && decoy.entity().isValid()) {
      Loc at = decoy.entity().location();
      AdaptApi.scheduler().runAt(at, () -> crumbleWhenDone(decoy, block, owner, at), WATCH_TICKS);
      return;
    }
    ParticleSpec grit = Particles.blockCrack(AdaptApi.platform().host().items().blockState(block));
    Id sound = Id.minecraft("block." + BREAK_SOUNDS.getOrDefault(block.path(), "gravel") + ".break");
    cue(last, new FxCue(StealthDeclarations.cue("mound_crumble"), FxArgs.builder().id("block", block).id("sound", sound).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(grit, 5, 0, 0.45D, 0, 0.22D, 0.04D)
            .sound(sound, 0.42F, 0.8F));
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    watch.clear();
    super.unregister();
  }

  @ConfigDescription("A decoy left with a soft ground block in hand is packed from it and stands longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Phantom Decoy's lifetime a packed decoy stands, at levels 1, 2 and 3.", impact = "Higher values keep the decoy up longer.")
    double[] lifetimeByLevel = {1.5D, 2D, 2.5D};
  }
}
