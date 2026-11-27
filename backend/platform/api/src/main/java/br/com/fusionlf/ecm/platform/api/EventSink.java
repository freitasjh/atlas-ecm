package br.com.fusionlf.ecm.platform.api;

public interface EventSink {

    void send(OutboundEvent event, int attempt);
}
