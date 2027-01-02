package so.molfr.somlits.auth.client;

/** Implemented by the notification module later. Never log or publish the code. */
public interface SmsSender {
    void sendCode(String phone, String code);
}
