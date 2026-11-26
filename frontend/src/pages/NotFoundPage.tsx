import { Link } from 'react-router'

export function NotFoundPage() {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-2 bg-slate-50 px-4 text-center">
      <h1 className="text-2xl font-bold">Page not found</h1>
      <Link to="/" className="text-blue-600 underline">
        Back to home
      </Link>
    </div>
  )
}

/** Inside the app layout: a route that has no screen yet. */
export function ComingSoonPage() {
  return (
    <div className="space-y-2">
      <h1 className="text-2xl font-bold">Not available yet</h1>
      <p className="text-slate-600">This screen is part of a later milestone.</p>
      <Link to="/app" className="text-blue-600 underline">
        Back to dashboard
      </Link>
    </div>
  )
}
