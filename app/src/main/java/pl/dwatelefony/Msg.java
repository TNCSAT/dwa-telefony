package pl.dwatelefony;

import java.io.*;

/** Treść przesyłana między telefonami (zawsze w postaci zaszyfrowanej). */
final class Msg {
    static final String RING = "ring", MISSED = "missed", ANSWERED = "answered", TEXT = "text";
    String type = "", nonce = "", deviceId = "", deviceName = "", number = "", contact = "", text = "";
    long callId, ts;

    byte[] pack() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(b);
        for (String s : new String[]{type, nonce, deviceId, deviceName, number, contact, text}) o.writeUTF(s == null ? "" : s);
        o.writeLong(callId);
        o.writeLong(ts);
        return b.toByteArray();
    }

    static Msg unpack(byte[] data) throws IOException {
        DataInputStream i = new DataInputStream(new ByteArrayInputStream(data));
        Msg m = new Msg();
        m.type = i.readUTF(); m.nonce = i.readUTF(); m.deviceId = i.readUTF(); m.deviceName = i.readUTF();
        m.number = i.readUTF(); m.contact = i.readUTF(); m.text = i.readUTF();
        m.callId = i.readLong(); m.ts = i.readLong();
        return m;
    }

    String caller() {
        if (!contact.isEmpty()) return number.isEmpty() ? contact : contact + " (" + number + ")";
        return number.isEmpty() ? "numer nieznany" : number;
    }
}
