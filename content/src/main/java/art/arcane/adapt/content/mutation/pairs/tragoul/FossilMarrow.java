package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.event.entity.EntityPickupItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Discovery, third ability: a bone globe you collect and each bone Archaeologist digs up for you are
 * worth several bones for Marrow Armor, paid out as extra bones.
 */
public final class FossilMarrow extends PairAbility<FossilMarrow.Config> {

  private final Map<UUID, Integer> owed = new ConcurrentHashMap<>();

  public FossilMarrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
    requires(TragoulMarrowArmor.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bonesByLevel, level), 1);
  }

  /** Bone Harvest takes a collected globe away at HIGHEST; a bone globe gone here was collected. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityPickupItemEvent e) {
    ItemEntityRef globe = e.item();
    if (!(e.entity() instanceof PlayerRef player) || globe.isValid() || !TragOulDeclarations.isBoneGlobe(globe.item())
        || !globe.data().has(TragoulBoneHarvest.GLOBE_KEY) || getActiveLevel(player) <= 0
        || MarrowSpends.level(player) <= 0) {
      return;
    }
    owed.put(player.uuid(), byLevel(getConfig().bonesByLevel, getActiveLevel(player)));
    fire(player, null, player.location(), false, globe.location());
    owed.remove(player.uuid());
  }

  /** Archaeologist adds its find to the inventory; the bones that arrived by the next tick were dug up. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBrushEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || MarrowSpends.level(player) <= 0
        || MarrowSpends.level(DiscoveryArchaeologist.ID, player) <= 0) {
      return;
    }
    int before = MarrowSpends.count(player, MarrowSpends.BONE);
    Loc dug = e.block().center();
    AdaptApi.scheduler().runEntity(player, () -> dugUp(player, before, dug), 1L);
  }

  private void dugUp(PlayerRef player, int before, Loc dug) {
    int found = MarrowSpends.count(player, MarrowSpends.BONE) - before;
    int level = getActiveLevel(player);
    if (found <= 0 || level <= 0 || !player.isOnline()) {
      return;
    }
    owed.put(player.uuid(), found * (byLevel(getConfig().bonesByLevel, level) - 1));
    fire(player, null, player.location(), false, dug);
    owed.remove(player.uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int bones = Math.min(getConfig().maxBonesAtOnce, owed.getOrDefault(player.uuid(), 0));
    if (bones <= 0) {
      return Outcome.MISSED;
    }
    List<ItemRef> overflow = player.inventory().addItem(AdaptApi.platform().host().items().create(MarrowSpends.BONE, bones));
    overflow.forEach((ItemRef item) -> player.world().dropItemNaturally(player.location().position(), item));
    Loc source = context(Loc.class);
    if (source != null && TragoulCues.flyIn(AdaptApi.platform().host().items().create(MarrowSpends.BONE), source, player,
        bones)) {
      TragoulCues.play(this, source, TragOulDeclarations.CUE_FOSSIL, FxArgs.EMPTY, FxPriority.TRANSITION, player,
          (FxEmitter ignored) -> {
          });
      return Outcome.INSTANT;
    }
    fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .particle(Particles.WHITE_ASH, 8, 0D, 0D, 0D, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_BONE_BLOCK_HIT, 0.5F, 1.5F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Bone globes and bones Archaeologist digs up are worth several bones each.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bones a bone globe or a dug up bone is worth at levels 1, 2 and 3.", impact = "Higher values keep Marrow Armor stocked longer.")
    int[] bonesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most bones paid out at once.", impact = "Caps the payout from a single find.")
    int maxBonesAtOnce = 16;
  }
}
