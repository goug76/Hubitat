// Goug Labs | MIT
library(name: 'Http', namespace: 'gouglabs', author: 'John Goughenour',
    description: 'Read a JSON object with a bounded timeout')

String glHttpVersion() { '0.1.0' }

Map glHttpRead(String url) {
    Map result = null
    try {
        httpGet([uri:url, contentType:'application/json', timeout:5]) { response ->
            if (response.status == 200 && response.data instanceof Map) result = response.data
        }
    } catch (Exception ignored) {
        return null
    }
    return result
}
