package art.arcane.adapt.client.protocol;

/**
 * The kind of a toast card. {@link #MASTERWORK} goes out as {@link #SIGNATURE} to a session older than
 * {@link ClientProtocol#MASTERWORK_VERSION}.
 */
public enum ToastKind {
  LEVEL_UP,
  KNOWLEDGE,
  UNLOCK,
  DISCOVERY,
  GENERIC,
  CHALLENGE,
  SIGNATURE,
  MASTERWORK
}
