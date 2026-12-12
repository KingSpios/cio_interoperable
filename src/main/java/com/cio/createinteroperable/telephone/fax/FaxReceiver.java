package com.cio.createinteroperable.telephone.fax;

/**
 * Something that takes faxes arriving at a telephone: the fax machine to come. A block entity
 * standing at the phone's own position that implements this is found by itself; anything
 * else (a machine cabled to a phone) registers a finder with {@link FaxReceivers#register}.
 */
public interface FaxReceiver {

    /** Whether it picks up a ringing fax call by itself (after the usual two rings). */
    default boolean answersFax() {
        return true;
    }

    /** Whether it can take a fax now: powered, paper, ink. */
    boolean canReceiveFax();

    /** A whole fax has come in. */
    void receiveFax(FaxDocument fax);
}
