// Goug Labs | MIT | 0.1.0
definition(name:'Goug Labs Device Health', namespace:'gouglabs', author:'John Goughenour',
    description:'Review device reports and last activity on demand.', category:'Convenience', iconUrl:'', iconX2Url:'')
preferences { page(name:'overview') }
void installed() {}
void updated() {}

def overview() {
    dynamicPage(name:'overview', title:'Device health', install:true, uninstall:true) {
        section('Devices on this hub') {
            input 'sensors', 'capability.sensor', title:'Sensors', multiple:true, required:false, submitOnChange:true
            input 'actuators', 'capability.actuator', title:'Actuators', multiple:true, required:false, submitOnChange:true
            input 'quietHours', 'number', title:'Flag inactivity after this many hours', range:'1..8760', defaultValue:24, submitOnChange:true
            paragraph 'Reopen this page to update the snapshot. Quiet means no recent activity. A driver status is its last reported assessment.'
        }
        def rows = healthRows()
        section("Snapshot — ${rows.size()} devices") {
            if (!rows) paragraph 'Select devices above to begin.'
            ['offline','degraded','quiet','unknown','disabled','online','recent'].each { group ->
                def matches = rows.findAll { it.status == group }
                if (matches) paragraph "${group.toUpperCase()} (${matches.size()})"
                matches.each { row -> paragraph "${row.label} — ${row.detail}" }
            }
        }
    }
}

private String safeLabel(value) {
    return (value ?: 'Unnamed').toString().replace('&','&amp;').replace('<','&lt;').replace('>','&gt;')
}

List healthRows() {
    long snapshot = now()
    long limit = Math.max(1, Math.min(8760, (settings.quietHours ?: 24) as int)) * 3600000L
    def selected = [:]
    ((settings.sensors ?: []) + (settings.actuators ?: [])).each { d -> selected[d.id] = d }
    return selected.values().collect { d ->
        def row = [label:safeLabel(d.displayName), status:'unknown', detail:'No activity recorded']
        try {
            def reported = d.hasAttribute('healthStatus') ? d.currentValue('healthStatus')?.toString()?.toLowerCase() : null
            if (reported in ['unknown','online','degraded','offline','disabled']) {
                row.status = reported
                row.detail = 'Driver report'
                if (d.hasAttribute('consecutiveFailures')) {
                    def count = d.currentValue('consecutiveFailures')
                    if (count != null) row.detail += ', failures ' + safeLabel(count.toString())
                }
            } else {
                def last = d.getLastActivity()
                if (last instanceof Date && last.time <= snapshot) {
                    row.status = snapshot - last.time >= limit ? 'quiet' : 'recent'
                    row.detail = 'Last activity ' + last.format('MMM d, yyyy h:mm a z', location.timeZone ?: TimeZone.getTimeZone('UTC'))
                }
            }
        } catch (Exception ignored) {
            row.detail = 'Details unavailable'
        }
        return row
    }.sort { a,b -> a.label <=> b.label }
}
