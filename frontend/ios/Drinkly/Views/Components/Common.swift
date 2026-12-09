import SwiftUI
import UIKit

struct Card<Content: View>: View {
    var title: String?
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if let title {
                Text(title)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Theme.muted)
            }
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(18)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 22))
    }
}

/// Shrinks and dims slightly while pressed, so every tap gets visible feedback.
struct PressableButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.96 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
            .animation(.spring(duration: 0.25), value: configuration.isPressed)
    }
}

extension ButtonStyle where Self == PressableButtonStyle {
    static var pressable: PressableButtonStyle { PressableButtonStyle() }
}

extension View {
    /// The main button of a screen or sheet: Liquid Glass (prominent) on iOS 26, a filled capsule before.
    @ViewBuilder
    func prominentCapsuleButton(size: ControlSize = .large) -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            buttonStyle(.glassProminent).tint(Theme.blue).controlSize(size)
        } else {
            buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(Theme.blue).controlSize(size)
        }
        #else
        buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(Theme.blue).controlSize(size)
        #endif
    }

    /// A secondary button: Liquid Glass on iOS 26, a bordered capsule before.
    @ViewBuilder
    func secondaryCapsuleButton() -> some View {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            buttonStyle(.glass).tint(Theme.blue)
        } else {
            buttonStyle(.bordered).buttonBorderShape(.capsule).tint(Theme.blue)
        }
        #else
        buttonStyle(.bordered).buttonBorderShape(.capsule).tint(Theme.blue)
        #endif
    }
}

/// Text field that only saves when confirmed, so the backend isn't re-queried on every keystroke.
struct CommitTextField: View {
    let value: String
    var isURL = false
    let onCommit: (String) -> Void

    @State private var text = ""

    init(value: String, isURL: Bool = false, onCommit: @escaping (String) -> Void) {
        self.value = value
        self.isURL = isURL
        self.onCommit = onCommit
    }

    private var trimmed: String { text.trimmingCharacters(in: .whitespaces) }
    private var changed: Bool { !trimmed.isEmpty && trimmed != value }

    var body: some View {
        HStack {
            TextField("", text: $text)
                .keyboardType(isURL ? .URL : .default)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.done)
                .onSubmit { if changed { onCommit(trimmed) } }
            if changed {
                Button { onCommit(trimmed) } label: {
                    Image(systemName: "checkmark.circle.fill").font(.title3).foregroundStyle(Theme.blue)
                }
                .accessibilityLabel("Save")
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(Theme.sky, in: RoundedRectangle(cornerRadius: 14))
        .onAppear { text = value }
        .onChange(of: value) { _, new in text = new }
    }
}

/// A text or password field with an icon in front, on the light page color, and an optional small hint under it.
struct InputField: View {
    let placeholder: String
    @Binding var text: String
    let icon: String
    var secure = false
    var contentType: UITextContentType?
    var keyboard = UIKeyboardType.default
    var capitalization = TextInputAutocapitalization.never
    var hint: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            field
            if let hint {
                Text(hint)
                    .font(.caption)
                    .foregroundStyle(Theme.muted)
                    .padding(.leading, 14)
            }
        }
    }

    private var field: some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .foregroundStyle(Theme.muted)
                .frame(width: 20)
                .accessibilityHidden(true)
            Group {
                if secure {
                    SecureField(placeholder, text: $text)
                } else {
                    TextField(placeholder, text: $text)
                        .keyboardType(keyboard)
                        .textInputAutocapitalization(capitalization)
                }
            }
            .textContentType(contentType)
            .autocorrectionDisabled()
            .foregroundStyle(Theme.ink)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 13)
        .background(Theme.sky, in: RoundedRectangle(cornerRadius: 14))
    }
}

/// A line with "or" in the middle, between two ways of doing the same thing.
struct OrDivider: View {
    var body: some View {
        HStack(spacing: 12) {
            Rectangle().fill(Theme.line).frame(height: 1)
            Text("or").font(.footnote.weight(.semibold)).foregroundStyle(Theme.muted)
            Rectangle().fill(Theme.line).frame(height: 1)
        }
        .accessibilityHidden(true)
    }
}

/// An error under a form, in red with an icon.
struct FormError: View {
    let message: String

    var body: some View {
        Label(message, systemImage: "exclamationmark.circle.fill")
            .font(.footnote)
            .foregroundStyle(Theme.red)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A card titled "Developer Settings" that stays collapsed until tapped, for things like the server address.
struct DeveloperSettingsCard<Content: View>: View {
    @ViewBuilder var content: Content
    @State private var expanded = false

    var body: some View {
        Card {
            Button {
                withAnimation(.snappy) { expanded.toggle() }
            } label: {
                HStack {
                    Text("Developer Settings")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Theme.muted)
                    Spacer()
                    Image(systemName: "chevron.down")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Theme.muted)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue(expanded ? "Expanded" : "Collapsed")

            if expanded {
                content
            }
        }
    }
}
