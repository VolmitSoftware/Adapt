package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Stealth leading Pickaxe, second ability: each ore you mine while crouched gives back a little hunger. */
public final class SneakRations extends PairAbility<SneakRations.Config> {
  private static final int CRUMB_TICKS = 10;
  private final Map<UUID, Double> owed = new ConcurrentHashMap<>();

  public SneakRations(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().foodPerOreByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !player.isSneaking() || getActiveLevel(player) <= 0 || !PickaxeVein.isOre(e.block().type())) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    owed.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.foodLevel() >= 20) {
      return Outcome.MISSED;
    }
    double total = owed.getOrDefault(player.uuid(), 0D) + byLevel(getConfig().foodPerOreByLevel, use.level());
    int whole = (int) Math.floor(total);
    owed.put(player.uuid(), total - whole);
    if (whole > 0) {
      player.setFoodLevel(Math.min(20, player.foodLevel() + whole));
    }
    BlockBreakEvent broken = context(BlockBreakEvent.class);
    Id ore = broken == null ? null : broken.block().type();
    Loc from = broken == null ? use.at() : broken.block().center();
    if (from != null) {
      crumb(player, from, ore, whole > 0);
    }
    return Outcome.INSTANT;
  }

  /** The owner alone sees a crumb of the ore hop from the block to their hand, eaten when it is a whole point. */
  private void crumb(PlayerRef player, Loc from, @Nullable Id ore, boolean bite) {
    FxArgs.Builder args = FxArgs.builder().vector("from", from.position()).flag("bite", bite);
    if (ore != null) {
      args.id("block", ore);
    }
    StealthFx.ownCue(this, player, new FxCue(StealthDeclarations.cue("sneak_rations"), args.build()), CRUMB_TICKS, () -> {
      FxEmitter fx = fx(from, FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player);
      if (ore != null) {
        fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(ore)), 2, 0D, 0D, 0D, 0.3D, 0D);
      }
      if (bite) {
        fx(player.location(), FxPriority.TRAIL, FxKind.AESTHETIC, player).only(player)
            .sound(Sounds.ENTITY_GENERIC_EAT, 0.3F, 1.4F);
      }
    });
    StealthFx.pack(this, from, player, PackLook.FRAGMENT, null, 0.3D, 4, player);
  }

  @Override
  public void unregister() {
    owed.clear();
    super.unregister();
  }

  @ConfigDescription("Each ore you mine while crouched gives back a little hunger.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hunger points given back per ore mined crouched at levels 1, 2 and 3; halves add up.", impact = "Higher values feed you more while mining.")
    double[] foodPerOreByLevel = {1D, 1.5D, 2.5D};
  }
}
