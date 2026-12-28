package br.com.archstudio.shared.domain.model;

/** Communication types that can be drawn between two components. */
public enum Protocol {
    HTTP(false), REST(false), SOAP(false), GRPC(false), WEBSOCKET(false), SSE(false), JDBC(false), TCP(false),
    EVENT(true), MESSAGING(true), REPLICATION(true);

    private final boolean asyncByNature;

    Protocol(boolean asyncByNature) {
        this.asyncByNature = asyncByNature;
    }

    public boolean asyncByNature() {
        return asyncByNature;
    }
}
