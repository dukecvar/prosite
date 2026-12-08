import ReactMarkdown from 'react-markdown'

/** Renders markdown without raw HTML (react-markdown escapes it); external links open safely. */
export default function Markdown({ source }: { source: string }) {
  return (
    <div className="markdown">
      <ReactMarkdown
        components={{
          a: ({ node: _node, href, children, ...rest }) => {
            const external = typeof href === 'string' && /^https?:\/\//i.test(href)
            return external ? (
              <a {...rest} href={href} target="_blank" rel="noopener noreferrer">
                {children}
              </a>
            ) : (
              <a {...rest} href={href}>
                {children}
              </a>
            )
          },
        }}
      >
        {source}
      </ReactMarkdown>
    </div>
  )
}
