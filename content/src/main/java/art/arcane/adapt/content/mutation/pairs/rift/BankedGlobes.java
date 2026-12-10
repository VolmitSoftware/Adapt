package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.UUID;

/**
 * Rift leading TragOul, third ability: Bone Harvest globes from your kills that lie uncollected for a while go to
 * your ender chest. A banked globe keeps its kind; right-click one in your main hand to take its buff.
 */
public final class BankedGlobes extends PairAbility<BankedGlobes.Config> {
  private static final DataKey<Byte> BANKED_KEY = DataKey.adapt("rift-banked-globe", DataCodecs.BYTE);
  /** A banked globe cracking open in the hand: a short crack and a burst in the globe's colour. */
  public static final Id TAKE_CUE = Id.adapt("rift/banked_globe_take");
  private static final Rgb BLOOD = new Rgb(190, 30, 40);
  private static final Rgb BONE = new Rgb(232, 226, 205);
  private static final double GLOBE_SEARCH = 1.5D;

  public BankedGlobes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("snowball"));
    registerPairItem("banked_bone_globe", () -> banked(TragoulBoneHarvest.globe(false)));
    registerPairItem("banked_blood_globe", () -> banked(TragoulBoneHarvest.globe(true)));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration((double) byLevel(getConfig().bankAfterMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    boolean farmed = Mutations.farmed(killer, e.entity());
    Loc at = e.entity().location();
    AdaptApi.scheduler().runAt(at, () -> watch(killer, at, farmed), 1L);
  }

  /** Queues each globe of the killer's lying at the kill for the bank. */
  private void watch(PlayerRef killer, Loc at, boolean farmed) {
    UUID owner = killer.uuid();
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), GLOBE_SEARCH, GLOBE_SEARCH + 1D, GLOBE_SEARCH),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef item && owner.equals(item.owner())
            && item.data().has(TragoulBoneHarvest.GLOBE_KEY))) {
      ItemEntityRef globe = (ItemEntityRef) entity;
      long delay = Math.max(1L, byLevel(getConfig().bankAfterMillisByLevel, Math.max(1, getActiveLevel(killer))) / 50L);
      AdaptApi.scheduler().runEntity(killer, () -> fire(killer, null, killer.location(), farmed, globe), delay);
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef held = player.inventory().mainHand();
    if (held == null || held.isEmpty() || !held.data().has(BANKED_KEY)) {
      return;
    }
    if (BlockClicks.opensBlock(e)) {
      e.setUseItem(UseResult.DENY);
      return;
    }
    e.setCancelled(true);
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    if (harvest == null || !harvest.isEnabled() || getActiveLevel(player) <= 0) {
      return;
    }
    boolean blood = held.data().get(BANKED_KEY) == (byte) 1;
    player.inventory().setMainHand(held.amount() <= 1
        ? AdaptApi.platform().host().items().empty() : held.copyWithAmount(held.amount() - 1));
    harvest.applyBuff(player, blood, Math.max(1, harvest.ownerEffectLevel(player.uuid())));
    Fx.cue(this, RiftFidelity.hand(player), new FxCue(TAKE_CUE, FxArgs.builder().color("color", blood ? BLOOD : BONE)
        .build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter unused) -> {
        });
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef globe = context(ItemEntityRef.class);
    if (globe == null || !globe.isValid() || globe.isDead() || !AdaptApi.scheduler().owns(globe)) {
      return Outcome.MISSED;
    }
    ItemRef banked = banked(globe.item());
    PlayerRef player = use.player();
    if (!RiftEnderStash.store(player, banked)) {
      return Outcome.MISSED;
    }
    Loc from = globe.location();
    globe.remove();
    if (!RiftFidelity.intoTear(this, banked, from, RiftFidelity.hand(player), player)) {
      RiftVoidMagnet.pullFx(this, player, 1);
    }
    return Outcome.INSTANT;
  }

  /** A copy of a Bone Harvest globe stack that can be used from the hand. */
  private static ItemRef banked(ItemRef globe) {
    ItemRef banked = globe.copy();
    banked.data().set(BANKED_KEY, (byte) (TragOulDeclarations.isBloodGlobe(banked) ? 1 : 0));
    return banked;
  }

  @ConfigDescription("Bone Harvest globes left lying go to your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds a globe lies uncollected before it goes to the ender chest, at levels 1, 2 and 3.", impact = "Lower values bank globes sooner; keep them below the globe's lifetime or it fades first.")
    long[] bankAfterMillisByLevel = {5_000L, 4_000L, 3_000L};
  }
}
