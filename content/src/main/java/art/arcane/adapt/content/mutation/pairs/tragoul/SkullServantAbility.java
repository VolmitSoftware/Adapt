package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A servant raised while the ability is ready wears a head the subclass names, without spending anything, and its hits
 * may wither what they strike. The servant keeps its skeleton body: the pack can only raise skeletons.
 */
abstract class SkullServantAbility<C extends PairAbility.Config> extends ServantRaiseAbility<C> {
  private static final Id WITHER_SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Id WITHER = Id.minecraft("wither");
  private static final int MAX_TRACKED = 256;

  private final Map<UUID, Crown> crowned = new ConcurrentHashMap<>();

  protected SkullServantAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef servant = context(MobRef.class);
    PlayerRef player = use.player();
    Id head = crown(player);
    if (servant == null || !servant.isValid() || head == null) {
      return Outcome.MISSED;
    }
    servant.setEquipment(EquipmentSlot.HEAD, AdaptApi.platform().host().items().create(head));
    servant.setEquipmentDropChance(EquipmentSlot.HEAD, 0F);
    if (crowned.size() >= MAX_TRACKED) {
      crowned.keySet().removeIf((UUID id) -> {
        EntityRef entity = AdaptApi.platform().host().entity(id);
        return entity == null || !entity.isValid() || entity.isDead();
      });
    }
    crowned.put(servant.uuid(), new Crown(use.level(), head));
    crown(servant, use.level());
    Fx.attach(this, servant, FxCue.of(aura()), FxKind.AESTHETIC, player);
    boolean wither = WITHER_SKULL.equals(head);
    TragoulCues.play(this, servant.location().add(0, 1.6D, 0), TragOulDeclarations.CUE_SKULL_CROWN,
        FxArgs.builder().id("head", head).build(), FxPriority.GAMEPLAY, player, (FxEmitter fx) -> fx
            .burst(Particles.SOUL_FIRE_FLAME, 10, 0.3D)
            .sound(wither ? Sounds.ENTITY_WITHER_SKELETON_HURT : Sounds.ENTITY_SKELETON_AMBIENT, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof MobRef servant) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Crown crown = crowned.get(servant.uuid());
    int ticks = crown == null ? 0 : witherTicks(crown.level(), crown.head());
    if (ticks > 0 && !victim.isDead()) {
      victim.addEffect(EffectInstance.of(WITHER, ticks, 0));
      TragoulCues.play(this, victim.location().add(0, victim.height() * 0.6D, 0), TragOulDeclarations.CUE_WITHER_FLASH,
          FxArgs.EMPTY, FxPriority.COMBAT, null, (FxEmitter ignored) -> {
          });
    }
  }

  /** The head a servant raised now by the player wears, read at the raise; null to leave it plain. */
  protected abstract @Nullable Id crown(PlayerRef player);

  /** The cue the worn skull carries on the servant while it lives. */
  protected abstract Id aura();

  /** What else the crowned servant gains at {@code level}; nothing by default. */
  protected void crown(MobRef servant, int level) {
  }

  /** Ticks of Wither each hit of a servant crowned with {@code head} at {@code level} leaves; 0 for none. */
  protected abstract int witherTicks(int level, Id head);

  private record Crown(int level, Id head) {
  }
}
