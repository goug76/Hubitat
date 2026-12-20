// Generated from examples/logging/switch-observer.groovy. Edit the source and rebuild.
// Goug Labs | MIT | Read-only switch observer
definition(name: 'Goug Labs Logging Observer', namespace: 'gouglabs', author: 'John Goughenour',
    description: 'Test shared logging with a virtual switch.', category: 'Convenience', iconUrl: '', iconX2Url: '')
preferences {
    section('Virtual switch') {
        input 'sourceSwitch', 'capability.switch', title: 'Test switch', required: true
    }
    section('Logging') {
        input 'infoEnabled', 'bool', title: 'Enable description logging', defaultValue: true
        input 'debugEnabled', 'bool', title: 'Enable debug logging for 30 minutes', defaultValue: false
    }
}


boolean glIsDriver() { false }
def glLogOwner() { app }
String glComponentVersion() { '0.1.0' }

void installed() { initialize() }
void updated() { initialize() }
void initialize() {
    unsubscribe()
    subscribe(sourceSwitch, 'switch', 'switchHandler')
    subscribe(location, 'systemStart', 'restoreLogging')
    glInitLogging()
}
void restoreLogging(evt) { glInitLogging() }
void switchHandler(evt) {
    glLogDebug("Received switch event with Logging ${glLoggingVersion()}")
    glLogInfo("Observed ${evt.value}")
}

// Included library: gouglabs.Logging
String glLoggingVersion() { '0.1.0' }

// The consumer selects the owner and supplies its own version string.
private String glLine(String message) {
    def owner = glLogOwner()
    String label = glIsDriver() ? owner.displayName : (owner.label ?: owner.name)
    return "${label} [v${glComponentVersion()}] ${message}"
}

void glLogInfo(String message) {
    if (settings.infoEnabled != false) log.info(glLine(message))
}

void glLogWarn(String message) { log.warn(glLine(message)) }
void glLogError(String message) { log.error(glLine(message)) }

void glLogDebug(String message) {
    if (settings.debugEnabled && state.glDebugUntil != null && now() < state.glDebugUntil) {
        log.debug(glLine(message))
    }
}

void glInitLogging() {
    unschedule('glExpireDebug')
    if (!settings.debugEnabled) {
        state.remove('glDebugUntil')
        return
    }
    if (state.glDebugUntil == null) state.glDebugUntil = now() + 1800000L
    glExpireDebug()
}

// Early callbacks (including a prior session's timer) preserve the active deadline.
void glExpireDebug() {
    if (state.glDebugUntil == null) return
    long remaining = (state.glDebugUntil as long) - now()
    if (remaining > 0 && settings.debugEnabled) {
        int delay = (int) Math.ceil(remaining / 1000.0d)
        runIn(delay, 'glExpireDebug', [overwrite: true])
        return
    }
    if (settings.debugEnabled) {
        glLogOwner().updateSetting('debugEnabled', [type: 'bool', value: 'false'])
    }
    state.remove('glDebugUntil')
}
