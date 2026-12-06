package com.eventmaster.corba;

import javax.rmi.CORBA.Stub;
import javax.rmi.CORBA.StubDelegate;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;

/**
 * Delegue minimal exige par javax.rmi.CORBA.Stub (fournie par glassfish-corba-omgapi, dont le delegue reel
 * est dans le gros ORB GlassFish). JacORB teste seulement l'existence de cette classe (RMI-IIOP) ; nos souches
 * IDL ne l'utilisent jamais. Enregistre via la propriete systeme javax.rmi.CORBA.StubClass.
 */
public class RmiStubDelegate implements StubDelegate {
    @Override public int hashCode(Stub self) { return System.identityHashCode(self); }
    @Override public boolean equals(Stub self, Object obj) { return self == obj; }
    @Override public String toString(Stub self) { return "RmiStub@" + System.identityHashCode(self); }
    @Override public void connect(Stub self, org.omg.CORBA.ORB orb) { }
    @Override public void readObject(Stub self, ObjectInputStream s) throws IOException, ClassNotFoundException { s.defaultReadObject(); }
    @Override public void writeObject(Stub self, ObjectOutputStream s) throws IOException { s.defaultWriteObject(); }
}
