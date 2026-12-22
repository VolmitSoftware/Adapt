package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.ability.Minions;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerLook;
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

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Unarmed leading Swords, first ability: a sword Unbroken Combo's finisher knocks from a mob lands in your empty hand,
 * and your first hit with it is an Executioner's Edge hit.
 */
public final class CatchBlade extends DisarmAbility<CatchBlade.Config> {
  private static final Id EDGE_GLINT = LayerLook.declare(Id.adapt("unarmed/edge_glint"), LayerLook.NONE);
  private final Map<UUID, Edge> edges = playerState();

  private record Edge(ItemRef sword, long until) {
  }

  public CatchBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().executeBonus, 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (ItemKinds.isSword(item) && !ItemKinds.isItem(player.inventory().mainHand())
        && !Mutations.farmed(player, victim) && !Minions.isMinion(victim)) {
      fire(player, victim, victim.location(), false, new Caught(item, dropped));
    }
  }

  /** The sword the finisher took, and it on the ground when the mob dropped it. */
  private record Caught(ItemRef sword, @Nullable ItemEntityRef dropped) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Caught caught = context(Caught.class);
    PlayerRef player = use.player();
    LivingRef victim = use.target();
    if (caught == null || victim == null || ItemKinds.isItem(player.inventory().mainHand())) {
      return Outcome.MISSED;
    }
    ItemEntityRef dropped = caught.dropped();
    boolean onGround = dropped != null && dropped.isValid();
    ItemRef sword = (onGround ? dropped.item() : caught.sword()).copy();
    UnarmedFx.flyIn(sword, onGround ? dropped.location() : victim.location().add(0D, victim.height() * 0.6D, 0D), player);
    player.inventory().setMainHand(sword);
    if (onGround) {
      dropped.remove();
    }
    edges.put(player.uuid(), new Edge(sword.copy(), System.currentTimeMillis() + getConfig().edgeMillis));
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
    Edge edge = edges.get(player.uuid());
    if (edge == null || getActiveLevel(player) <= 0 || System.currentTimeMillis() > edge.until()) {
      edges.remove(player.uuid());
      return;
    }
    if (edge.sword().isSimilar(player.inventory().mainHand()) && canDamageTarget(player, e.entity())
        && edges.remove(player.uuid(), edge)) {
      e.setDamage(e.damage() * (1D + getConfig().executeBonus));
      cue(e.entity().location().add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("execute_edge"), FxArgs.builder()
          .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 12, 0.2D, 0.3D, 0.2D, 0.3D, 0D));
    }
  }

  @ConfigDescription("Catch the sword your finisher takes from a mob. Your first strike with that blade within ten seconds hits 50% harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage bonus of the first hit, as Executioner's Edge at its top level adds.", impact = "Higher values hit harder.")
    double executeBonus = 0.5D;
    @ConfigDoc(value = "Time the execution waits for its hit, in milliseconds.", impact = "Higher values give longer to land it.")
    long edgeMillis = 10_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 12_000L, 8000L};
    }
  }
}
