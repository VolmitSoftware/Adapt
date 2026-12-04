package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.client.protocol.ToastKind;
import art.arcane.adapt.client.server.hud.ClientToasts;
import art.arcane.adapt.client.server.hud.ToastNotification;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.engine.notification.Notification;
import art.arcane.adapt.engine.notification.TitleNotification;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.MasterworkMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.volmlib.util.localization.LanguageAudience;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * The moment a player masterworks a skill: the challenge-complete sound, the skill's ceremony round the player for everyone
 * near, a title naming the skill (and a masterwork toast on clients that draw toasts), and a chat line for other
 * players as {@code masterwork.announce} allows.
 */
public final class MasterworkMoment {
  static final String ICON = "minecraft:netherite_upgrade_smithing_template";
  private static final String GROUP = "masterwork";

  private MasterworkMoment() {
  }

  /**
   * Plays the moment for {@code player}. A {@code preview} plays the sound, ceremony, title and toast only: no chat
   * line to the player or the others.
   */
  public static void celebrate(PlayerRef player, Skill<?> skill, boolean preview) {
    if (player == null || skill == null || !player.isOnline()) {
      return;
    }
    player.playSound(null, Sounds.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 1F, 1F);
    stage(player, skill);
    notifyPlayer(player, skill, preview);
    if (!preview) {
      announce(player, skill);
    }
  }

  private static void stage(PlayerRef player, Skill<?> skill) {
    MasterworkCeremony ceremony = AdaptApi.services().find(MasterworkCeremony.class).orElse(null);
    if (ceremony == null) {
      return;
    }
    Runnable play = () -> {
      try {
        ceremony.play(skill, player);
      } catch (RuntimeException failure) {
        AdaptLog.error("The masterwork ceremony of " + skill.getId() + " failed", failure);
      }
    };
    if (Tasks.isOwnedByCurrentRegion(player)) {
      play.run();
    } else {
      Tasks.runEntity(player, play);
    }
  }

  private static void notifyPlayer(PlayerRef player, Skill<?> skill, boolean preview) {
    AdaptPlayer adaptPlayer = adaptPlayer(player);
    if (adaptPlayer == null) {
      return;
    }
    SkillHost host = SkillHost.of(skill);
    try (LanguageAudience.Scope audience = LanguageAudience.open(player.uuid())) {
      String name = host.masterworkDisplayName(0);
      List<Notification> notifications = new ArrayList<>(2);
      notifications.add(TitleNotification.builder()
          .in(250)
          .stay(2200)
          .out(900)
          .group(GROUP)
          .displayDurationMillis(3350)
          .title(name)
          .subtitle(C.GOLD + AdaptLanguage.text(MasterworkMessages.MASTERWORKED))
          .build());
      if (ToastNotification.shown(player)) {
        notifications.add(new ToastNotification(ClientToasts.toast(ToastKind.MASTERWORK, IconRef.item(ICON),
            host.masterworkTitle(), host.masterworkPerk(), SkillHost.lineKey(skill)), GROUP, List.of()));
      } else {
        notifications.add(MasterworkNotice.toast(skill));
      }
      adaptPlayer.getNot().queue(notifications.toArray(new Notification[0]));
      if (!preview) {
        MasterworkNotice.tell(player, skill);
      }
    }
  }

  private static void announce(PlayerRef player, Skill<?> skill) {
    AdaptConfig.Masterwork config = AdaptConfig.get().getMasterwork();
    for (PlayerRef recipient : recipients(player, config, onlinePlayers())) {
      try (LanguageAudience.Scope audience = LanguageAudience.open(recipient.uuid())) {
        recipient.sendMessage(C.GRAY + AdaptLanguage.text(MasterworkMessages.ANNOUNCE,
            untrusted("player", player.name()), trusted("skill", SkillHost.of(skill).masterworkDisplayName(0) + C.GRAY)));
      }
    }
  }

  /** The players told of {@code player}'s masterwork: nobody, those near them in their world, or everyone else online. */
  static List<PlayerRef> recipients(PlayerRef player, AdaptConfig.Masterwork config, Collection<? extends PlayerRef> online) {
    if (config.getAnnounce() == AdaptConfig.Masterwork.Announce.OFF) {
      return List.of();
    }
    Loc at = player.location();
    double reachSquared = (double) config.getAnnounceRadius() * config.getAnnounceRadius();
    List<PlayerRef> recipients = new ArrayList<>();
    for (PlayerRef other : online) {
      if (other.uuid().equals(player.uuid())) {
        continue;
      }
      if (config.getAnnounce() == AdaptConfig.Masterwork.Announce.SERVER) {
        recipients.add(other);
        continue;
      }
      Loc there = other.location();
      if (at != null && there != null && at.sameWorld(there) && there.distanceSquared(at) <= reachSquared) {
        recipients.add(other);
      }
    }
    return recipients;
  }

  private static Collection<? extends PlayerRef> onlinePlayers() {
    AdaptCore core = AdaptCore.current();
    return core == null ? List.of() : core.getPlatform().host().onlinePlayers();
  }

  private static AdaptPlayer adaptPlayer(PlayerRef player) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    return server == null ? null : server.getOnlineAdaptPlayer(player.uuid());
  }
}
