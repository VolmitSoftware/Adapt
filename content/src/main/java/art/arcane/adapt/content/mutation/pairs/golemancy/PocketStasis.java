package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Golemancy leading Rift, second ability: a golem you pack with Stasis goes straight into your ender chest. Take its
 * Dormant Golem out anywhere and wake it there; one you took out stays with you.
 */
public final class PocketStasis extends PairAbility<PocketStasis.Config> {
  private static final DataKey<Byte> POCKETED = DataKey.adapt("golem_pocketed", DataCodecs.BYTE);

  public PocketStasis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heldByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0 && slot(player.inventory().contents()) >= 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    InventoryRef ender = player.enderChest();
    int held = 0;
    for (ItemRef item : ender.contents()) {
      held += dormant(item) ? item.amount() : 0;
    }
    int limit = byLevel(getConfig().heldByLevel, use.level());
    int slot = slot(player.inventory().contents());
    if (slot < 0 || held >= limit) {
      return Outcome.MISSED;
    }
    ItemRef packed = player.inventory().item(slot).copy();
    packed.data().set(POCKETED, (byte) 1);
    if (!ender.addItem(packed).isEmpty()) {
      return Outcome.MISSED;
    }
    player.inventory().clear(slot);
    cue(player.location(), FxCue.of(GolemancyDeclarations.CUE_VOID_RIPPLE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.REVERSE_PORTAL, 12, 0D, 0.6D, 0D, 0.3D, 0.02D).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 1.4F));
    return Outcome.INSTANT;
  }

  /** The first freshly packed Dormant Golem in {@code contents}: one this ability has not stored before. */
  private static int slot(List<ItemRef> contents) {
    for (int slot = 0; slot < contents.size(); slot++) {
      ItemRef item = contents.get(slot);
      if (dormant(item) && !item.data().has(POCKETED)) {
        return slot;
      }
    }
    return -1;
  }

  private static boolean dormant(ItemRef item) {
    return item != null && !item.isEmpty() && GolemItems.kindOf(item).filter((GolemItemKind kind) -> kind == GolemItemKind.DORMANT_GOLEM).isPresent();
  }

  @ConfigDescription("Golems you pack with Stasis go straight into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Dormant Golems your ender chest holds this way at levels 1, 2 and 3.", impact = "Higher values store more golems.")
    int[] heldByLevel = {2, 4, 6};
  }
}
