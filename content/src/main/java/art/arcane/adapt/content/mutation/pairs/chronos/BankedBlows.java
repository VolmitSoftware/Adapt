package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Chronos leading Blocking, first ability: a share of every blow your raised shield stops is banked in the shield. A
 * Mirror Guard return adds the whole bank to the reflected hit and a Tempered Aegis bash deals it on top of its own
 * damage. The bank fades when you stop blocking and empties when an axe disables the shield.
 */
public final class BankedBlows extends PairAbility<BankedBlows.Config> {
  static final Id CUE = Id.adapt("chronos/banked_blows");
  private static final Id MACE_SMASH = Id.minecraft("item.mace.smash_ground");
  private static final double MILLIS_PER_SECOND = 1000D;
  private static final double MIN_BANK = 0.05D;

  private final Map<UUID, Bank> banks = playerState();
  private final Subscription blocks;
  private final Subscription returns;
  private final Subscription bashes;

  public BankedBlows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_ingot"));
    blocks = MirrorGuard.onBlocked(this::blocked);
    returns = MirrorGuard.onReflect(this::reflected);
    bashes = TemperedAegis.onBash(this::bashed);
  }

  /** What the shield holds, the milliseconds it last took a hit, and the dispatch of that hit. */
  private record Bank(double amount, long stamp, long dispatch) {
  }

  /** One release: where the bank goes, and what it dealt for the caller to read back. */
  private static final class Release {
    private final LivingRef target;
    private final boolean bash;
    private double dealt;

    private Release(LivingRef target, boolean bash) {
      this.target = target;
      this.bash = bash;
    }
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    returns.cancel();
    bashes.cancel();
    super.unregister();
  }

  /** What the player's shield holds now, after any fade. */
  public double held(PlayerRef player) {
    Bank bank = banks.get(player.uuid());
    return bank == null ? 0D : faded(bank, AdaptApi.clock().millis());
  }

  private double faded(Bank bank, long now) {
    double idle = now - bank.stamp() - getConfig().fadeAfterMillis;
    if (idle <= 0D) {
      return bank.amount();
    }
    return bank.amount() * Math.max(0D, 1D - getConfig().fadePerSecond * (idle / MILLIS_PER_SECOND));
  }

  private boolean feeds(PlayerRef defender, LivingRef attacker) {
    if (attacker.uuid().equals(defender.uuid())) {
      return false;
    }
    if (attacker instanceof PlayerRef rival) {
      return !defender.isOnTeamWith(rival) && canPVP(defender, rival.location()) && canDamageTarget(defender, rival);
    }
    return attacker.has(EntityTrait.ENEMY) && !Mutations.farmed(defender, attacker);
  }

  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(defender);
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    if (level <= 0 || attacker == null || !feeds(defender, attacker)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Bank bank = banks.get(defender.uuid());
    if (bank != null && bank.dispatch() == hit.dispatchId()) {
      return;
    }
    double stopped = Math.max(hit.blockedDamage(), hit.damage());
    if (hit.cause() == DamageCause.BLOCK_EXPLOSION || hit.cause() == DamageCause.ENTITY_EXPLOSION) {
      stopped = Math.min(stopped, getConfig().explosionCap);
    }
    double gain = stopped * byLevel(getConfig().shareByLevel, level);
    if (!(gain > 0D)) {
      return;
    }
    double cap = byLevel(getConfig().capByLevel, level);
    double carried = bank == null ? 0D : faded(bank, now);
    double filled = Math.min(cap, carried + gain);
    banks.put(defender.uuid(), new Bank(filled, now, hit.dispatchId()));
    fill(defender, filled / cap, false);
  }

  private double reflected(PlayerRef guard, LivingRef attacker, double damage) {
    Release release = new Release(attacker, false);
    fire(guard, attacker, attacker.location(), false, release);
    return damage + release.dealt;
  }

  private void bashed(PlayerRef striker, LivingRef target) {
    fire(striker, target, target.location(), false, new Release(target, true));
  }

  @Override
  public Outcome run(BlockUse use) {
    Release release = context(Release.class);
    PlayerRef player = use.player();
    if (release == null) {
      return Outcome.MISSED;
    }
    LivingRef target = release.target;
    Bank bank = banks.get(player.uuid());
    double stored = bank == null ? 0D : faded(bank, AdaptApi.clock().millis());
    if (stored < MIN_BANK || !target.isValid() || target.isDead() || !canDamageTarget(player, target)
        || !player.location().sameWorld(target.location())
        || player.location().distanceSquared(target.location()) > getConfig().releaseRange * getConfig().releaseRange) {
      return Outcome.MISSED;
    }
    banks.remove(player.uuid());
    double amount = target instanceof PlayerRef ? Math.min(stored, getConfig().playerReleaseCap) : stored;
    release.dealt = amount;
    if (release.bash) {
      AbilityDamage.deal(target, amount, player);
    }
    fill(player, 1D, true);
    return Outcome.INSTANT;
  }

  /** The bank is emptied when an axe knocks the shield down. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ShieldDisableEvent e) {
    if (banks.remove(e.player().uuid()) != null) {
      cue(e.player(), new FxCue(CUE, FxArgs.builder().number("fill", 0D).flag("spent", true).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, e.player(), (FxEmitter cueFx) -> cueFx.sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.4F, 0.6F));
    }
  }

  /** The shield rim brightens as the bank fills; a release bursts a brass ring off the shield face. */
  private void fill(PlayerRef player, double share, boolean release) {
    Hand shieldHand = BlockingShields.isShield(player.inventory().offHand()) ? Hand.OFF_HAND : Hand.MAIN_HAND;
    Vec3 rim = rim(player, shieldHand);
    float pitch = (float) (0.8D + 0.8D * Math.min(1D, share));
    cue(player, new FxCue(CUE, FxArgs.builder().flag("mainHand", shieldHand == Hand.MAIN_HAND).flag("release", release)
            .number("fill", Math.min(1D, share)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.6F), release ? 10 : 3, rim.x(), rim.y(), rim.z(),
              0.2D, 0D);
          if (release) {
            cueFx.particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.8F), 14, rim.x(), rim.y(), rim.z(), 0.45D, 0.02D)
                .sound(MACE_SMASH, 0.35F, 1.4F);
          } else {
            cueFx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1F).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, pitch);
          }
        });
    ChronosCues.packCard(this, player.location().add(rim.x(), rim.y(), rim.z()), player, PackLook.STAR,
        release ? SkillMaterial.CHRONOS_BRASS : SkillMaterial.CHRONOS_AMETHYST, release ? 0.3D : 0.2D, Quat.IDENTITY, 4);
  }

  /** The rim of the shield in {@code hand}, from the feet: under the shield face and out toward that hand. */
  static Vec3 rim(PlayerRef player, Hand hand) {
    Loc feet = player.location();
    Loc face = FxAnchors.shield(player, hand);
    return new Vec3(face.x() - feet.x(), face.y() - feet.y() - 0.1D, face.z() - feet.z())
        .add(FxAnchors.side(player, hand).multiply(0.1D));
  }

  @ConfigDescription("Blows your raised shield stops are banked in it; a Mirror Guard return or a Tempered Aegis bash releases the bank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each stopped blow that is banked at levels 1, 2 and 3.", impact = "Higher values fill the bank faster.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most health points the bank holds at levels 1, 2 and 3.", impact = "Higher values raise the single release.")
    double[] capByLevel = {12D, 20D, 30D};
    @ConfigDoc(value = "Most one blocked explosion adds to the bank, before the share.", impact = "Higher values let blasts charge the shield.")
    double explosionCap = 6D;
    @ConfigDoc(value = "Most of the bank a release adds to a hit on a player.", impact = "Higher values make a release hit players harder.")
    double playerReleaseCap = 8D;
    @ConfigDoc(value = "Milliseconds without a block before the bank starts to fade.", impact = "Higher values keep the bank longer between fights.")
    long fadeAfterMillis = 5000L;
    @ConfigDoc(value = "Share of the bank that fades each second once it starts.", impact = "Higher values empty the bank sooner.")
    double fadePerSecond = 0.2D;
    @ConfigDoc(value = "Farthest a release reaches, in blocks.", impact = "Higher values release into targets farther away.")
    double releaseRange = 4.5D;
  }
}
