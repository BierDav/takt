import SwiftUI
import WidgetKit

struct Step: TimelineEntry {
    var date: Date = .now
    var title = "Takt öffnen"
    var time = "Dein Tag"
    var count = "Zur Tagesansicht"
}

struct Steps: TimelineProvider {
    func placeholder(in context: Context) -> Step {
        Step(title: "Einen Song lang Timing üben", time: "15 Minuten", count: "Heute")
    }

    private func read() -> Step {
        guard let dir = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: "G5K3D2J5Y9.at.quickme.takt"),
              let data = try? Data(contentsOf: dir.appendingPathComponent("step.json")),
              let lines = try? JSONDecoder().decode([String].self, from: data), lines.count == 4 else { return Step() }
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.dateFormat = "yyyy-MM-dd"
        guard lines[3] == fmt.string(from: .now) else { return Step() }
        return Step(title: lines[0], time: lines[1], count: lines[2])
    }

    func getSnapshot(in context: Context, completion: @escaping (Step) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : read())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<Step>) -> Void) {
        completion(Timeline(entries: [read()], policy: .after(.now.addingTimeInterval(15 * 60))))
    }
}

@main
struct TaktWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "TaktStep", provider: Steps()) { step in
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text("Takt").bold()
                    Spacer()
                    Text(step.time).lineLimit(1).minimumScaleFactor(0.65)
                }.font(.caption).foregroundStyle(Color(red: 0.78, green: 0.70, blue: 1))
                Spacer()
                Text(step.title).font(.system(.title3, design: .rounded, weight: .bold))
                    .privacySensitive().lineLimit(3).minimumScaleFactor(0.72)
                Spacer()
                Text(step.count).font(.caption).foregroundStyle(Color(red: 1, green: 0.59, blue: 0.48))
            }
            .foregroundStyle(.white)
            .containerBackground(Color(red: 0.137, green: 0.122, blue: 0.192), for: .widget)
        }
        .configurationDisplayName("Mein nächster Schritt")
        .description("Deine nächste Etappe und die Erfolge dieser Woche.")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}
