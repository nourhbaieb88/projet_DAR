package com.eventmaster.messaging;

import java.io.Serializable;

/**
 * Message metier echange via JMS.
 * <ul>
 *   <li>Queue (prive) : userId renseigne, un seul destinataire (selecteur "userId = N").</li>
 *   <li>Topic (public) : userId == null, aucune donnee personnelle (disponibilite d'un evenement).</li>
 * </ul>
 * {@code msgId} est un identifiant unique (UUID) permettant au client d'ignorer les doublons.
 */
public record EventMessage(String msgId, String type, String title, String body, Long userId, Long eventId,
                           Integer available, String status) implements Serializable {

    public static final String T_AVAILABILITY = "AVAILABILITY";

    public boolean isPrivate() { return userId != null; }
}
