package br.com.fusionlf.ecm.platform.api;

public class EventDeliveryException extends RuntimeException {

    public EventDeliveryException(String message) {
        super(message);
    }

    public EventDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
