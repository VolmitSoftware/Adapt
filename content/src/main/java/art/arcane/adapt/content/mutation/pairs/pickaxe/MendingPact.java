package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Pickaxes leading Enchanting, second ability: Unbreakable Pact holding a Mending pickaxe pulls nearby orbs in. */
public final class MendingPact extends PairAbility<MendingPact.Config> {
  private static final Id MENDING = Id.minecraft("mending");

  public MendingPact(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(PickaxeSignals.UNBREAKABLE_PACT);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pullRadiusByLevel, level), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !PickaxeSignals.pactHeld(e) || e.item().enchantmentLevel(MENDING) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().pullRadiusByLevel, use.level());
    Loc to = player.location().add(0, 0.5D, 0);
    int pulled = 0;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (pulled >= getConfig().maxOrbs) {
        break;
      }
      if (entity.has(EntityTrait.EXPERIENCE_ORB) && entity.isValid()) {
        cue(entity.location(),
            new FxCue(PickaxesDeclarations.CUE_ORB_STREAK, FxArgs.builder().entity("target", player.uuid()).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
            });
        entity.teleport(to, TeleportCause.PLUGIN);
        pulled++;
      }
    }
    if (pulled == 0) {
      return Outcome.MISSED;
    }
    cue(to, new FxCue(PickaxesDeclarations.CUE_ORB_GATHER, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.ENCHANT, 12, 0, 0.3D, 0, 0.5D, 0.5D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("When Unbreakable Pact holds a Mending pickaxe, nearby experience orbs are pulled to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Pull radius in blocks at levels 1, 2 and 3.", impact = "Higher values gather orbs from farther away.")
    int[] pullRadiusByLevel = {6, 8, 10};
    @ConfigDoc(value = "Most orbs pulled at once.", impact = "Higher values gather more orbs but move more entities.")
    int maxOrbs = 32;
  }
}
