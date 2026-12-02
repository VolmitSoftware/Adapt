package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.LayerLook;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unarmed leading Swords, first ability: a sword Disarm knocks loose can land in your empty hand, and your first hit
 * with it is an Executioner's Edge hit.
 */
public final class CatchBlade extends DisarmAbility<CatchBlade.Config> {
  private static final Id EDGE_GLINT = LayerLook.declare(Id.adapt("unarmed/edge_glint"), LayerLook.aura(0xC9A8FF));
  private final Map<UUID, Long> edges = new ConcurrentHashMap<>();

  public CatchBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (dropped != null && ItemKinds.isSword(dropped.item()) && !ItemKinds.isItem(player.inventory().mainHand())) {
      fire(player, victim, victim.location(), false, dropped);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef dropped = context(ItemEntityRef.class);
    PlayerRef player = use.player();
    if (dropped == null || !dropped.isValid() || ItemKinds.isItem(player.inventory().mainHand())
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    UnarmedFx.flyIn(dropped.item(), dropped.location(), player);
    player.inventory().setMainHand(dropped.item().copy());
    dropped.remove();
    edges.put(player.uuid(), System.currentTimeMillis() + getConfig().edgeMillis);
    UnarmedFx.layer(player, EDGE_GLINT, 1, null, (int) (getConfig().edgeMillis / 50L), null);
    cue(player, FxCue.of(UnarmedDeclarations.cue("catch_blade")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.9F, 1.3F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    Long until = edges.remove(player.uuid());
    if (until != null && System.currentTimeMillis() <= until) {
      e.setDamage(e.damage() * (1D + getConfig().executeBonus));
      cue(e.entity().location().add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("execute_edge"), FxArgs.builder()
          .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 12, 0.2D, 0.3D, 0.2D, 0.3D, 0D));
    }
  }

  @ConfigDescription("A sword knocked loose by Disarm can land in your empty hand; its first hit is an execution.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance the sword lands in your hand at levels 1, 2 and 3.", impact = "Higher values catch it more often.")
    double[] chanceByLevel = {0.33D, 0.66D, 1D};
    @ConfigDoc(value = "Damage bonus of the first hit, as Executioner's Edge at its top level adds.", impact = "Higher values hit harder.")
    double executeBonus = 0.5D;
    @ConfigDoc(value = "Time the execution waits for its hit, in milliseconds.", impact = "Higher values give longer to land it.")
    long edgeMillis = 10_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 25_000L, 20_000L};
    }
  }
}
