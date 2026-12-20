// Goug Labs | John Goughenour | MIT | 0.2.0 | https://github.com/goug76/Hubitat
library(name: "SampleLibrary", namespace: "gouglabs", author: "John Goughenour",
        description: "Shared text helpers", category: "utility")
String gougCleanText(String value) { value?.trim() ?: "" }
